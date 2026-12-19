package com.company.pm.system.service.impl;

import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveResult;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.base.ModuleCode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.config.AppProperties;
import com.company.pm.common.seq.SeqService;
import com.company.pm.system.entity.SysArchiveRecord;
import com.company.pm.system.mapper.SysArchiveRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.DigestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 归档：{模块中文名}_{文件名称}_{yyyyMMdd}_{2位流水号}.{ext}
 * 目录：ARCHIVE_ROOT/{模块中文名}/
 * 流水号来自 sys_seq（行锁），同日递增、跨日重置，并发不重号。
 */
@Service
public class ArchiveServiceImpl implements ArchiveService {

    private static final Logger log = LoggerFactory.getLogger(ArchiveServiceImpl.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final SysArchiveRecordMapper recordMapper;
    private final SeqService seqService;
    private final AppProperties props;

    public ArchiveServiceImpl(SysArchiveRecordMapper recordMapper, SeqService seqService, AppProperties props) {
        this.recordMapper = recordMapper;
        this.seqService = seqService;
        this.props = props;
    }

    @Override
    public ArchiveResult archive(ArchiveCommand cmd) {
        String moduleLabel = ModuleCode.of(cmd.getModuleCode()).getLabel();
        LocalDate today = LocalDate.now();
        long seq = seqService.next("archive:" + moduleLabel, today);
        String ext = cmd.getExt() == null || cmd.getExt().isBlank() ? "xlsx" : cmd.getExt();
        String safeName = (cmd.getFileName() == null ? "归档文件" : cmd.getFileName()).replaceAll("[\\\\/:*?\"<>|]", "_");
        String fileName = String.format("%s_%s_%s_%02d.%s", moduleLabel, safeName, DAY.format(today), seq, ext);

        Path dir = Paths.get(props.getArchiveRoot()).resolve(moduleLabel);
        Path target = dir.resolve(fileName);
        try {
            Files.createDirectories(dir);
            Files.write(target, cmd.getContent());
        } catch (IOException e) {
            throw new RuntimeException("归档文件写入失败：" + e.getMessage(), e);
        }

        String md5 = DigestUtils.md5DigestAsHex(cmd.getContent());
        SysArchiveRecord rec = new SysArchiveRecord();
        rec.setModule(cmd.getModuleCode());
        rec.setObjectType(cmd.getObjectType());
        rec.setObjectId(cmd.getObjectId());
        rec.setVersionNo(cmd.getVersionNo());
        rec.setFileName(fileName);
        rec.setFilePath(moduleLabel + "/" + fileName);
        rec.setMd5(md5);
        rec.setSize((long) cmd.getContent().length);
        rec.setTriggerType(cmd.getTriggerType());
        try {
            recordMapper.insert(rec);
        } catch (RuntimeException e) {
            // 台账没落成，刚写的归档文件不能留成孤儿
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
                log.warn("归档台账写入失败后清理文件失败：{}", target);
            }
            throw e;
        }
        // 外层事务回滚时把已写盘的归档文件一并删掉（归档目录不在 FileGcService 扫描范围）
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (IOException e) {
                            log.warn("事务回滚清理归档文件失败 {}：{}", target, e.getMessage());
                        }
                    }
                }
            });
        }
        log.info("归档完成 {} -> {}", fileName, rec.getFilePath());
        return new ArchiveResult(rec.getId(), fileName, rec.getFilePath(), md5);
    }

    @Override
    public int nextVersionNo(String moduleCode, String objectType, Long objectId) {
        SysArchiveRecord last = recordMapper.selectOne(new LambdaQueryWrapper<SysArchiveRecord>()
                .eq(SysArchiveRecord::getModule, moduleCode)
                .eq(SysArchiveRecord::getObjectType, objectType)
                .eq(SysArchiveRecord::getObjectId, objectId == null ? 0L : objectId)
                .orderByDesc(SysArchiveRecord::getVersionNo)
                .last("LIMIT 1"));
        return last == null || last.getVersionNo() == null ? 1 : last.getVersionNo() + 1;
    }
}
