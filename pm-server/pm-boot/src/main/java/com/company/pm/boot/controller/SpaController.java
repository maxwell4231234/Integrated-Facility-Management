package com.company.pm.boot.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.company.pm.common.annotation.PublicApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * SPA 页面入口：Vue Router 用 history 模式，/doc/list 这类地址在磁盘上没有对应文件，
 * 统一返回 index.html 交给前端路由；刷新页面不会 404。
 *
 * 只匹配「不超过 3 段且不含点」的路径（现有页面最深是 /maintenance/works/:id），
 * 带扩展名的请求与 /api/** 不会进来，避免把 HTML 当静态资源返回。
 */
@PublicApi(reason = "前端页面入口：只返回静态 HTML，真正的数据仍由 /api/** 鉴权")
@Controller
public class SpaController {

    private static final Logger log = LoggerFactory.getLogger(SpaController.class);

    private final Path index;
    /** 移动端入口 web/m/index.html；没有产物时为 null */
    private final Path mobileIndex;

    public SpaController(@Value("${app.web-root:}") String webRoot) {
        Path root = null;
        if (webRoot != null && !webRoot.isBlank()) {
            Path p = Paths.get(webRoot).toAbsolutePath().normalize();
            if (Files.isDirectory(p) && Files.isReadable(p.resolve("index.html"))) {
                root = p;
            }
        }
        this.index = root == null ? null : root.resolve("index.html");
        Path mi = root == null ? null : root.resolve("m").resolve("index.html");
        this.mobileIndex = (mi != null && Files.isReadable(mi)) ? mi : null;
        if (this.index != null) {
            log.info("SPA 页面入口已启用：{}", this.index);
        }
        if (this.mobileIndex != null) {
            log.info("移动端页面入口已启用：{}", this.mobileIndex);
        }
    }

    @GetMapping({"/", "/{p1:[^\\.]*}", "/{p1:[^\\.]*}/{p2:[^\\.]*}", "/{p1:[^\\.]*}/{p2:[^\\.]*}/{p3:[^\\.]*}"})
    public ResponseEntity<Resource> index(@PathVariable(required = false) String p1) {
        if (p1 != null && "api".equals(p1)) {
            return ResponseEntity.notFound().build();
        }
        if (index == null) {
            return ResponseEntity.notFound().build();
        }
        return html(index);
    }

    /**
     * 移动端 SPA 入口：`/m`、`/m/`、`/m/records`、`/m/records/1` 一律回落到 `web/m/index.html`。
     *
     * 2026-12-13 在 63 上实测到的两个错：
     * - `/m/`（带斜杠）不匹配任何映射 → 404，入口直接打不开；
     * - `/m/records` 被上面的 `/{p1}/{p2}` 接走 → 返回 **PC 端** index.html（viewport=1366），
     *   手机上打开深链接会跳进桌面版。
     * 下面这组映射比 `/{p1}/**` 更具体，Spring 会优先选中。
     */
    @GetMapping({"/m", "/m/", "/m/{p1:[^\\.]*}", "/m/{p1:[^\\.]*}/{p2:[^\\.]*}",
                 "/m/{p1:[^\\.]*}/{p2:[^\\.]*}/{p3:[^\\.]*}"})
    public ResponseEntity<Resource> mobileSpa() {
        if (mobileIndex == null) {
            return ResponseEntity.notFound().build();
        }
        return html(mobileIndex);
    }

    private ResponseEntity<Resource> html(Path file) {
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(file));
    }
}
