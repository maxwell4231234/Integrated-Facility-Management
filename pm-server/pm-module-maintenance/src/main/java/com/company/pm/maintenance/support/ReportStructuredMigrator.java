package com.company.pm.maintenance.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.maintenance.dto.ReportItem;
import com.company.pm.maintenance.entity.MntReport;
import com.company.pm.maintenance.entity.MntReportTplCat;
import com.company.pm.maintenance.mapper.MntReportMapper;
import com.company.pm.maintenance.mapper.MntReportTplCatMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 维保报告结构化迁移：把旧字段转换成新结构，在应用启动时执行一次（幂等）。
 *
 * <p>做三件事：
 * <ol>
 *   <li>{@code items_text + extra_items} → {@code items_json}，同时尝试解析 {@code care_time}</li>
 *   <li>{@code photo_pages} 的每个 slot 补 {@code itemRef: null}</li>
 *   <li>{@code mnt_report_tpl_cat.items} → {@code items_json}</li>
 * </ol>
 *
 * <p><b>幂等</b>：全部以「目标字段为空 / 不含 itemRef」为触发条件，重复启动不会重复处理。
 *
 * <p><b>失败不阻塞启动</b>：单个报告失败只记 warn，不影响服务可用性 ——
 * 报告数据不能因为迁移器出问题而打不开。失败记录本次启动内不再重试（下次启动再试）。
 *
 * <p><b>不碰业务时间戳</b>：用 {@code LambdaUpdateWrapper} 直接改列，绕开 MyBatis-Plus 的
 * {@code updated_at} 自动填充 —— 迁移不是业务修改，不该让报告在列表里跳到最前面。
 */
@Component
public class ReportStructuredMigrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReportStructuredMigrator.class);

    private final MntReportMapper reportMapper;
    private final MntReportTplCatMapper catMapper;

    public ReportStructuredMigrator(MntReportMapper reportMapper, MntReportTplCatMapper catMapper) {
        this.reportMapper = reportMapper;
        this.catMapper = catMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        long t0 = System.currentTimeMillis();
        int items = safe(this::migrateReportItems, "检查项");
        int pages = safe(this::migratePhotoPages, "照片页");
        int cats = safe(this::migrateTemplateItems, "模板检查项");
        long cost = System.currentTimeMillis() - t0;

        if (items + pages + cats > 0) {
            log.info("维保报告结构化迁移完成：检查项 {} 条 / 照片页 {} 条 / 模板类别 {} 条，耗时 {} ms",
                    items, pages, cats, cost);
        } else {
            log.debug("维保报告结构化迁移：无需处理（{} ms）", cost);
        }
    }

    private int safe(MigrationStep step, String what) {
        try {
            return step.run();
        } catch (Exception e) {
            log.warn("{}迁移中断（不影响启动，下次启动会重试）：{}", what, e.getMessage(), e);
            return 0;
        }
    }

    @FunctionalInterface
    private interface MigrationStep {
        int run();
    }

    // ---------------------------------------------------------------- 检查项

    private int migrateReportItems() {
        List<MntReport> rows = reportMapper.selectList(new LambdaQueryWrapper<MntReport>()
                .select(MntReport::getId, MntReport::getItemsText, MntReport::getExtraItems,
                        MntReport::getCareTime, MntReport::getReportYear)
                .isNull(MntReport::getItemsJson));
        if (rows.isEmpty()) {
            return 0;
        }
        Set<Long> failed = new HashSet<>();
        int done = 0;
        for (MntReport r : rows) {
            if (failed.contains(r.getId())) {
                continue;
            }
            try {
                List<ReportItem> items = ReportItemConverter.fromText(r.getItemsText(), r.getExtraItems());
                LambdaUpdateWrapper<MntReport> u = new LambdaUpdateWrapper<MntReport>()
                        .eq(MntReport::getId, r.getId())
                        .set(MntReport::getItemsJson, ReportItemConverter.toJson(items));

                CareTimeParser.Range range = CareTimeParser.parse(r.getCareTime(), r.getReportYear());
                if (range != null) {
                    u.set(MntReport::getCareStartAt, range.start());
                    if (range.end() != null) {
                        u.set(MntReport::getCareEndAt, range.end());
                    }
                }
                reportMapper.update(null, u);
                done++;
                if (done % 500 == 0) {
                    log.info("检查项迁移进行中：{}/{}", done, rows.size());
                }
            } catch (Exception e) {
                failed.add(r.getId());
                log.warn("报告 {} 检查项迁移失败：{}", r.getId(), e.getMessage());
            }
        }
        return done;
    }

    // ---------------------------------------------------------------- 照片页

    private int migratePhotoPages() {
        // 一次性查出所有「还没带 itemRef」的报告。photo_pages 更新后仍非空，
        // 无法用「字段为空」判断，所以用 notLike 过滤，且不做分批（避免条件不变导致死循环）。
        // 过滤串带引号，避免说明文字里恰好出现 itemRef 这几个字母时被误跳过。
        List<MntReport> rows = reportMapper.selectList(new LambdaQueryWrapper<MntReport>()
                .select(MntReport::getId, MntReport::getPhotoPages)
                .isNotNull(MntReport::getPhotoPages)
                .ne(MntReport::getPhotoPages, "")
                .notLike(MntReport::getPhotoPages, "\"itemRef\""));
        int done = 0;
        for (MntReport r : rows) {
            if (ReportItemConverter.photoPagesHasItemRef(r.getPhotoPages())) {
                continue;
            }
            try {
                String normalized = ReportItemConverter.normalizePhotoPages(r.getPhotoPages());
                if (normalized != null && !normalized.equals(r.getPhotoPages())) {
                    reportMapper.update(null, new LambdaUpdateWrapper<MntReport>()
                            .eq(MntReport::getId, r.getId())
                            .set(MntReport::getPhotoPages, normalized));
                    done++;
                }
            } catch (Exception e) {
                log.warn("报告 {} 照片页迁移失败：{}", r.getId(), e.getMessage());
            }
        }
        return done;
    }

    // ---------------------------------------------------------------- 模板检查项

    private int migrateTemplateItems() {
        List<MntReportTplCat> rows = catMapper.selectList(new LambdaQueryWrapper<MntReportTplCat>()
                .select(MntReportTplCat::getId, MntReportTplCat::getItems)
                .isNull(MntReportTplCat::getItemsJson));
        int done = 0;
        for (MntReportTplCat c : rows) {
            try {
                List<ReportItem> items = ReportItemConverter.fromText(c.getItems(), null);
                catMapper.update(null, new LambdaUpdateWrapper<MntReportTplCat>()
                        .eq(MntReportTplCat::getId, c.getId())
                        .set(MntReportTplCat::getItemsJson, ReportItemConverter.toJson(items)));
                done++;
            } catch (Exception e) {
                log.warn("模板类别 {} 检查项迁移失败：{}", c.getId(), e.getMessage());
            }
        }
        return done;
    }
}
