package com.company.pm.boot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 前端静态资源（js/css/字体/图片）内置托管。
 *
 * 只接管 /assets/** 这类「带扩展名」的路径，页面路由交给 {@link com.company.pm.boot.controller.SpaController} 处理。
 * 这样不会与 Spring Boot 自带的 /** 静态处理器抢同一个 pattern（抢了会静默失效），
 * 也不会把 index.html 当成 js 返回。
 *
 * app.web-root 为空或目录不存在时完全不注册，行为退回「只有 API」。
 */
@Configuration
public class WebStaticConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebStaticConfig.class);

    /** 带 hash 的构建产物，可长缓存 */
    private static final int ASSET_CACHE_SECONDS = 365 * 24 * 3600;

    @Value("${app.web-root:}")
    private String webRoot;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path root = resolveRootOrNull(webRoot);
        if (root == null) {
            if (webRoot != null && !webRoot.isBlank()) {
                log.warn("app.web-root 不可用（目录不存在或缺 index.html），跳过内置静态托管：{}", webRoot);
            }
            return;
        }
        log.info("内置静态资源目录：{}", root);
        // 注意：pattern 里的 /assets 会被剥掉，资源定位必须指到 dist/assets，
        // 指到 dist 根会变成「找 dist/index-xxx.js」而永远 404
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(root.resolve("assets").toUri().toString())
                .setCachePeriod(ASSET_CACHE_SECONDS);
        registry.addResourceHandler("/favicon.ico", "/robots.txt")
                .addResourceLocations(root.toUri().toString())
                .setCachePeriod(3600);

        /*
         * 移动端产物挂在 web/m 下，必须单独映射一次。
         *
         * 2026-12-13 在 63 上踩到：升级到 1.3.5 后 `/m/index.html`、`/m/assets/*.js`
         * 全是 404 —— 因为这里只登记了根下的 /assets，子目录没人管。
         * 63 是 Spring Boot 单端口直接供页面的形态（没有 Nginx），
         * 所以 Nginx 配置里的 `location /m/` 一点忙都帮不上，必须在后端放行。
         *
         * 同样：pattern 的 /m/assets 会被剥掉，位置必须指到 web/m/assets。
         */
        Path mobile = root.resolve("m");
        if (Files.isDirectory(mobile) && Files.isReadable(mobile.resolve("index.html"))) {
            log.info("内置移动端静态资源目录：{}", mobile);
            registry.addResourceHandler("/m/assets/**")
                    .addResourceLocations(mobile.resolve("assets").toUri().toString())
                    .setCachePeriod(ASSET_CACHE_SECONDS);
        } else {
            log.info("未发现移动端产物 web/m（跳过 /m/assets 映射）：{}", mobile);
        }
    }

    /** 目录可用则返回规范化路径，否则 null */
    static Path resolveRootOrNull(String webRoot) {
        if (webRoot == null || webRoot.isBlank()) {
            return null;
        }
        Path root = Paths.get(webRoot).toAbsolutePath().normalize();
        if (!Files.isDirectory(root) || !Files.isReadable(root.resolve("index.html"))) {
            return null;
        }
        return root;
    }
}
