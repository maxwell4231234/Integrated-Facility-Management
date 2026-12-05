package com.company.pm.maintenance.config;

import com.company.pm.maintenance.service.MntReportTplService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 维保报告模板种子：首次启动从 classpath:report-templates.json 灌入 10 类设备模板。
 *
 * 幂等：表里已有数据就跳过，不会覆盖用户在线编辑过的内容。
 * 想恢复出厂模板，页面上点「恢复内置模板」即可。
 */
@Component
@Order(2)
public class ReportTplSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReportTplSeeder.class);
    private static final String RES = "report-templates.json";

    private final MntReportTplService tplService;
    private final ObjectMapper objectMapper;

    public ReportTplSeeder(MntReportTplService tplService, ObjectMapper objectMapper) {
        this.tplService = tplService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<MntReportTplService.SeedTpl> seeds = loadSeeds();
            int n = tplService.seedIfEmpty(seeds);
            if (n > 0) {
                log.info("维保报告模板已初始化：{} 类设备系统", n);
            }
        } catch (Exception e) {
            log.warn("维保报告模板初始化失败（不影响其他功能）：{}", e.getMessage());
        }
    }

    /** 读取内置模板 JSON，转成 Service 需要的种子结构 */
    public List<MntReportTplService.SeedTpl> loadSeeds() throws Exception {
        ClassPathResource res = new ClassPathResource(RES);
        if (!res.exists()) {
            throw new IllegalStateException("缺少内置模板文件 " + RES);
        }
        try (InputStream in = res.getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            List<MntReportTplService.SeedTpl> out = new ArrayList<>();
            for (JsonNode sys : root) {
                List<MntReportTplService.SeedCat> cats = new ArrayList<>();
                for (JsonNode c : sys.path("cats")) {
                    List<String> items = new ArrayList<>();
                    for (JsonNode it : c.path("items")) {
                        items.add(it.asText());
                    }
                    cats.add(new MntReportTplService.SeedCat(
                            c.path("catCode").asText(),
                            c.path("catName").asText(),
                            items,
                            c.path("materials").asText("")));
                }
                out.add(new MntReportTplService.SeedTpl(
                        sys.path("sysCode").asText(),
                        sys.path("sysName").asText(),
                        sys.path("shortName").asText(""),
                        sys.path("mntSystem").asText("OTHER"),
                        sys.path("docNo").asText(""),
                        sys.path("docVersion").asText(""),
                        sys.path("effDate").asText(""),
                        cats));
            }
            return out;
        }
    }
}
