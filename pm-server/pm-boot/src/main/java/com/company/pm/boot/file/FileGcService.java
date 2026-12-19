package com.company.pm.boot.file;

import com.company.pm.boot.file.mapper.FileRefMapper;
import com.company.pm.common.config.AppProperties;
import com.company.pm.common.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 孤儿文件回收。
 *
 * <p>为什么需要：业务侧删除一律只删台账行（因为 MD5 命名之后同一路径可能被多条记录共用，
 * 直接删会误伤），所以磁盘上的文件不会随删除消失。这里定期把「没有任何台账引用、
 * 且超过保护期」的文件收走。
 *
 * <p>回收不是删除：文件被移到 {@code {attachmentRoot}/.gc/{yyyyMMdd}/} 下，保留原相对路径，
 * 发现误判可以原样搬回。真正清空由运维按需处理（或后续加保留天数）。
 *
 * <p>判定「有引用」的口径（全部取 deleted = 0 的行）：
 * <ul>
 *   <li>mnt_work_attach / trn_attach / ctr_contract / prj_archive / doc_version / eqp_attach / mnt_report_photo 的 file_path</li>
 *   <li>tsk_deliverable.file_path 与 tsk_progress.photo_paths（任务交付物 / 任务现场照片）</li>
 *   <li>prj_progress.photo_paths（逗号分隔多路径）</li>
 *   <li>mnt_report.bundle_path 指向的整个目录（报告包里的照片、json、pdf 不逐条登记）</li>
 * </ul>
 *
 * <p>安全边界：
 * <ul>
 *   <li>保护期（默认 7 天）—— 上传了但还没落库的文件不会被扫走</li>
 *   <li>单次上限（默认 5000）—— 第一次跑不至于把整个盘搬空</li>
 *   <li>只扫 attachmentRoot 之下，且跳过 .gc 自身，不会递归搬自己</li>
 *   <li>dryRun —— 支持只出报表不动文件</li>
 * </ul>
 */
@Service
public class FileGcService {

    private static final Logger log = LoggerFactory.getLogger(FileGcService.class);

    /** 回收站目录名，放在 attachmentRoot 下便于同盘 move */
    public static final String GC_DIR = ".gc";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final FileRefMapper refMapper;
    private final FileStorageService storage;
    private final AppProperties props;

    public FileGcService(FileRefMapper refMapper, FileStorageService storage, AppProperties props) {
        this.refMapper = refMapper;
        this.storage = storage;
        this.props = props;
    }

    /** 按配置跑一次 */
    public GcResult run(boolean dryRun) {
        return run(dryRun, props.getFileGcProtectDays(), props.getFileGcMaxFiles());
    }

    public GcResult run(boolean dryRun, int protectDays, int maxFiles) {
        long t0 = System.currentTimeMillis();
        GcResult result = new GcResult();
        result.setDryRun(dryRun);

        Path root = storage.root();
        if (!Files.isDirectory(root)) {
            result.setCostMs(System.currentTimeMillis() - t0);
            return result;
        }

        Set<String> refs = referencedPaths();
        List<String> bundlePrefixes = bundlePrefixes();
        Instant cutoff = Instant.now().minus(Math.max(0, protectDays), ChronoUnit.DAYS);

        Path gcRoot = root.resolve(GC_DIR).resolve(DAY.format(LocalDate.now()));

        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> !root.relativize(p).startsWith(GC_DIR))
                    .toList();
            result.setScanned(files.size());

            for (Path p : files) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (refs.contains(rel)) {
                    result.setKept(result.getKept() + 1);
                    continue;
                }
                if (bundlePrefixes.stream().anyMatch(rel::startsWith)) {
                    result.setKeptByBundle(result.getKeptByBundle() + 1);
                    result.setKept(result.getKept() + 1);
                    continue;
                }
                long mtime = Files.getLastModifiedTime(p).toMillis();
                if (mtime > cutoff.toEpochMilli()) {
                    result.setProtectedNew(result.getProtectedNew() + 1);
                    continue;
                }
                result.setOrphan(result.getOrphan() + 1);
                if (result.getSamples().size() < 50) {
                    result.getSamples().add(rel);
                }
                if (dryRun) {
                    result.setBytes(result.getBytes() + Files.size(p));
                    continue;
                }
                if (maxFiles > 0 && result.getMoved() >= maxFiles) {
                    result.setSkippedByLimit(result.getSkippedByLimit() + 1);
                    continue;
                }
                long size = Files.size(p);
                if (moveTo(p, gcRoot.resolve(rel))) {
                    result.setMoved(result.getMoved() + 1);
                    result.setBytes(result.getBytes() + size);
                }
            }
        } catch (IOException e) {
            log.warn("文件回收扫描失败：{}", e.getMessage());
        }

        result.setCostMs(System.currentTimeMillis() - t0);
        return result;
    }

    /** 全系统被引用的相对路径集合 */
    public Set<String> referencedPaths() {
        Set<String> refs = new HashSet<>();
        addAll(refs, refMapper.mntWorkAttach());
        addAll(refs, refMapper.trnAttach());
        addAll(refs, refMapper.ctrContract());
        addAll(refs, refMapper.prjArchive());
        addAll(refs, refMapper.docVersion());
        addAll(refs, refMapper.eqpAttach());
        addAll(refs, refMapper.tskDeliverableFilePaths());
        addAll(refs, refMapper.mntReportPhoto());
        addAll(refs, refMapper.insRecordPhoto());
        addPhotoPaths(refs, refMapper.prjProgressPhotoPaths());
        addPhotoPaths(refs, refMapper.tskProgressPhotoPaths());
        return refs;
    }

    /** 报告包目录前缀，统一补上结尾的 '/' */
    public List<String> bundlePrefixes() {
        return refMapper.mntReportBundlePaths().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.endsWith("/") ? s : s + "/")
                .toList();
    }

    private static void addPhotoPaths(Set<String> refs, List<String> rows) {
        if (rows == null) {
            return;
        }
        for (String paths : rows) {
            if (paths == null) {
                continue;
            }
            for (String s : paths.split(",")) {
                String t = s.trim();
                if (!t.isEmpty()) {
                    refs.add(t);
                }
            }
        }
    }

    private static void addAll(Set<String> target, List<String> values) {
        if (values == null) {
            return;
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                target.add(v.trim());
            }
        }
    }

    /** 搬到回收站，保留原相对路径；同名已存在时加时间戳后缀 */
    private boolean moveTo(Path src, Path target) {
        try {
            Files.createDirectories(target.getParent());
            Path dest = target;
            if (Files.exists(dest)) {
                dest = target.resolveSibling(target.getFileName() + "." + System.nanoTime());
            }
            Files.move(src, dest, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            log.warn("回收文件失败 {}：{}", src, e.getMessage());
            return false;
        }
    }
}
