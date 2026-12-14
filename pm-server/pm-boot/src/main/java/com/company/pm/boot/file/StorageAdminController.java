package com.company.pm.boot.file;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.config.AppProperties;
import com.company.pm.system.constant.SysConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 存储运维口：看占用、跑回收（可试算）、清预览缓存。
 *
 * <p>回收本身是「移到 .gc 目录」而不是删除，误判可回滚，所以试算（dry-run）是默认建议姿势：
 * 先看清单，确认没把正常文件当孤儿，再真跑。
 */
@RestController
@RequestMapping("/api/system/storage")
public class StorageAdminController {

    private final FileGcService gcService;
    private final PreviewCacheService cacheService;
    private final AppProperties props;

    public StorageAdminController(FileGcService gcService, PreviewCacheService cacheService,
                                  AppProperties props) {
        this.gcService = gcService;
        this.cacheService = cacheService;
        this.props = props;
    }

    /** 各目录占用与当前策略，运维一眼看清盘被谁吃了 */
    @GetMapping("/status")
    @RequirePermission(module = SysConstants.SUB_STORAGE, action = "view")
    public R<Map<String, Object>> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("attachmentRoot", props.getAttachmentRoot());
        out.put("archiveRoot", props.getArchiveRoot());
        out.put("previewCache", props.getPreviewCache());
        out.put("attachments", dirStat(props.getAttachmentRoot()));
        out.put("archive", dirStat(props.getArchiveRoot()));
        out.put("cache", dirStat(props.getPreviewCache()));
        out.put("fileGcProtectDays", props.getFileGcProtectDays());
        out.put("fileGcMaxFiles", props.getFileGcMaxFiles());
        out.put("previewCacheDays", props.getPreviewCacheDays());
        return R.ok(out);
    }

    /** 试算：只列孤儿清单，不动文件 */
    @GetMapping("/gc/preview")
    @RequirePermission(module = SysConstants.SUB_STORAGE, action = "job")
    public R<GcResult> preview() {
        return R.ok(gcService.run(true));
    }

    /** 真跑一次回收：文件移入 .gc 目录，不是删除 */
    @PostMapping("/gc/run")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_STORAGE, action = "job")
    @AuditLog(module = "system", action = "file_gc", target = "attachment")
    public R<GcResult> run() {
        return R.ok(gcService.run(false));
    }

    /** 清预览缓存（可指定保留天数） */
    @PostMapping("/cache/clean")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_STORAGE, action = "job")
    @AuditLog(module = "system", action = "cache_clean", target = "preview_cache")
    public R<CleanResult> cleanCache(@RequestParam(required = false) Integer days) {
        return R.ok(days == null ? cacheService.clean() : cacheService.clean(days));
    }

    // ---------------------------------------------------------------- 内部

    private Map<String, Object> dirStat(String dir) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("path", dir);
        Path p = Paths.get(dir == null ? "" : dir);
        if (!Files.isDirectory(p)) {
            m.put("exists", false);
            m.put("files", 0);
            m.put("bytes", 0);
            return m;
        }
        long[] acc = new long[2];
        try (Stream<Path> walk = Files.walk(p)) {
            walk.filter(Files::isRegularFile).forEach(f -> {
                acc[0]++;
                try {
                    acc[1] += Files.size(f);
                } catch (IOException ignored) {
                    // 单个文件读不到不影响统计
                }
            });
        } catch (IOException ignored) {
            // 目录读不到就按 0 报，不阻断接口
        }
        m.put("exists", true);
        m.put("files", acc[0]);
        m.put("bytes", acc[1]);
        return m;
    }
}
