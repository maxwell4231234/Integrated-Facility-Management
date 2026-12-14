package com.company.pm.boot.controller;

import com.company.pm.common.annotation.PublicApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查：给 systemd / 监控 / 部署脚本用，不需要登录。
 * 只暴露「进程还活着 + 版本 + 当前时间」，不返回任何业务数据。
 */
@PublicApi(reason = "健康检查：运维探活与升级脚本使用，只回状态与版本，不含业务数据")
@RestController
public class HealthController {

    @Value("${spring.application.name:pm-server}")
    private String appName;

    @Value("${app.version:1.0.0}")
    private String version;

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("status", "UP");
        ret.put("app", appName);
        ret.put("version", version);
        ret.put("time", LocalDateTime.now().toString());
        return ret;
    }
}
