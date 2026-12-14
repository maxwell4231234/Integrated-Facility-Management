package com.company.pm.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.common.config.AppProperties;
import com.company.pm.common.exception.BizException;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.entity.SysArchiveRecord;
import com.company.pm.system.mapper.SysArchiveRecordMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;

@RestController
@RequestMapping("/api/system/archives")
public class ArchiveController {

    private final SysArchiveRecordMapper mapper;
    private final AppProperties props;

    public ArchiveController(SysArchiveRecordMapper mapper, AppProperties props) {
        this.mapper = mapper;
        this.props = props;
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_ARCHIVES, action = "archive")
    public R<PageResult<SysArchiveRecord>> page(@RequestParam(required = false) String module,
                                                @RequestParam(required = false) String objectType,
                                                @RequestParam(required = false) Long objectId,
                                                @RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "20") long size) {
        LambdaQueryWrapper<SysArchiveRecord> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(module), SysArchiveRecord::getModule, module)
                .eq(StringUtils.hasText(objectType), SysArchiveRecord::getObjectType, objectType)
                .eq(objectId != null, SysArchiveRecord::getObjectId, objectId)
                .orderByDesc(SysArchiveRecord::getId);
        return R.ok(PageResult.of(mapper.selectPage(new Page<>(page, size), w)));
    }

    @GetMapping("/{id}/download")
    @RequirePermission(module = SysConstants.SUB_ARCHIVES, action = "archive")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        SysArchiveRecord rec = mapper.selectById(id);
        if (rec == null) {
            throw BizException.notFound("归档记录不存在");
        }
        Path file = Paths.get(props.getArchiveRoot()).resolve(rec.getFilePath()).normalize();
        if (!file.startsWith(Paths.get(props.getArchiveRoot()).toAbsolutePath().normalize())
                && !file.toFile().exists()) {
            throw BizException.notFound("归档文件不存在");
        }
        if (!file.toFile().exists()) {
            throw BizException.notFound("归档文件不存在（可能已被人工清理）");
        }
        String encoded = URLEncoder.encode(rec.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment;filename=" + encoded + ";filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new FileSystemResource(file));
    }
}
