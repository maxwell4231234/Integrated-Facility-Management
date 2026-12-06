package com.company.pm.inventory.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvStockFlow;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvStockFlowMapper;
import com.company.pm.inventory.mapper.InvStockMapper;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 仓库管理定时任务：低库存 / 临期失效两档预警统计。
 *
 * <p>预警状态由查询实时计算、不落库（与「状态只存终态」一脉相承），
 * 定时任务的作用是每日汇总两档数量写入 {@code sys_job_log} 留痕，
 * 供系统管理里的「任务日志」查看历史趋势，停机不补跑。
 *
 * <p>带数据库任务锁（{@link JobLogService#tryLock}），多实例部署不会重复跑。
 */
@Component
public class InventoryJob {

    private static final Logger log = LoggerFactory.getLogger(InventoryJob.class);
    private static final String JOB_ALERT = "仓库库存预警";

    /** 临期失效判定窗口（天）：最近入库批次预计失效日距今天数 ≤ 该值视为临期 */
    private static final int EXPIRE_WINDOW_DAYS = 30;

    private final InvMaterialMapper materialMapper;
    private final InvStockMapper stockMapper;
    private final InvStockFlowMapper flowMapper;
    private final JobLogService jobLogService;

    public InventoryJob(InvMaterialMapper materialMapper, InvStockMapper stockMapper,
                        InvStockFlowMapper flowMapper, JobLogService jobLogService) {
        this.materialMapper = materialMapper;
        this.stockMapper = stockMapper;
        this.flowMapper = flowMapper;
        this.jobLogService = jobLogService;
    }

    /** 每天 00:40：统计低库存与临期失效数量，写任务日志（状态实时计算，不改数据） */
    @Scheduled(cron = "${app.jobs.inventory-alert-cron:0 40 0 * * ?}")
    public void alertReport() {
        String owner = "pm-node";
        if (!jobLogService.tryLock(JOB_ALERT, 10, owner)) {
            log.info("{}：其它实例正在执行，跳过", JOB_ALERT);
            return;
        }
        Long logId = jobLogService.start(JOB_ALERT, "auto");
        try {
            AlertSummary s = summarize();
            jobLogService.finish(logId, "SUCCESS", String.format(
                    "启用物料 %d 个 · 低库存 %d 种 · 临期失效 %d 种（%d 天内）",
                    s.materialCount, s.lowCount, s.expiringCount, EXPIRE_WINDOW_DAYS));
        } catch (Exception e) {
            log.error("库存预警统计失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    /** 汇总两档预警（供任务日志与可选的手工触发复用） */
    AlertSummary summarize() {
        AlertSummary s = new AlertSummary();
        LocalDate today = LocalDate.now();

        // 启用物料
        List<InvMaterial> materials = materialMapper.selectList(new LambdaQueryWrapper<InvMaterial>()
                .eq(InvMaterial::getActive, 1));
        s.materialCount = materials.size();

        // 每物料的实时库存合计
        List<InvStock> stocks = stockMapper.selectList(null);
        Map<Long, BigDecimal> qtyMap = new HashMap<>();
        for (InvStock st : stocks) {
            qtyMap.merge(st.getMaterialId(),
                    st.getQty() == null ? BigDecimal.ZERO : st.getQty(), BigDecimal::add);
        }

        // 每物料最近一次入库日期（流水方向 IN，按 occur_date 取最大）
        List<InvStockFlow> inFlows = flowMapper.selectList(new LambdaQueryWrapper<InvStockFlow>()
                .eq(InvStockFlow::getDirection, InvConstants.DIR_IN)
                .isNotNull(InvStockFlow::getOccurDate));
        Map<Long, LocalDate> lastInMap = new HashMap<>();
        for (InvStockFlow f : inFlows) {
            LocalDate cur = lastInMap.get(f.getMaterialId());
            if (cur == null || (f.getOccurDate() != null && f.getOccurDate().isAfter(cur))) {
                lastInMap.put(f.getMaterialId(), f.getOccurDate());
            }
        }

        for (InvMaterial m : materials) {
            BigDecimal qty = qtyMap.getOrDefault(m.getId(), BigDecimal.ZERO);
            // 低库存：qty ≤ min_stock
            if (m.getMinStock() != null && qty.compareTo(m.getMinStock()) <= 0) {
                s.lowCount++;
            }
            // 临期失效：设了保质期，且最近入库批次预计失效日在窗口内（或已过期）
            if (m.getShelfLifeDays() != null && m.getShelfLifeDays() > 0) {
                LocalDate lastIn = lastInMap.get(m.getId());
                if (lastIn != null) {
                    LocalDate expireAt = lastIn.plusDays(m.getShelfLifeDays());
                    if (!expireAt.isAfter(today.plusDays(EXPIRE_WINDOW_DAYS))) {
                        s.expiringCount++;
                    }
                }
            }
        }
        return s;
    }

    /** 预警汇总结果 */
    static class AlertSummary {
        int materialCount;
        int lowCount;
        int expiringCount;
    }
}
