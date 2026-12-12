package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 点检任务号 {@code DJ-yyyyMMdd-0001}，**按天归零**。
 *
 * <p>取号逻辑（序号表与任务表的对齐）见 {@link DailyNoGenerator}；本类只负责
 * 「序列键 + 前缀 + 日期取哪个」这三件业务口径：
 * <ul>
 *   <li>日期取自 {@code biz_date}（跨天班是窗口开始日），不是 {@code LocalDate.now()} ——
 *       否则凌晨 5 点生成「昨晚 22:00 的夜班任务」时，任务号会写成第二天，与业务日对不上</li>
 *   <li>序号按天归零，唯一键 {@code uk_ins_task_no} 兜底</li>
 * </ul>
 */
@Service
public class InsTaskNoGenerator {

    /** 序列键，与 {@code sys_seq.seq_key} 对应 */
    public static final String SEQ_KEY = "ins_task_no";
    public static final String PREFIX = "DJ-";
    public static final String LABEL = "任务号";

    /** 20261210 */
    public static final DateTimeFormatter DAY = DailyNoGenerator.DAY;

    /** 当天已用最大序号；实现见 {@link InsTaskNoFloor}，单测直接给 0 */
    @FunctionalInterface
    public interface Floor extends DailyNoGenerator.Floor {
    }

    private final DailyNoGenerator delegate;

    public InsTaskNoGenerator(SeqService seqService, Floor floor) {
        this.delegate = new DailyNoGenerator(seqService, floor);
    }

    /**
     * @param bizDate 业务日，不可为空
     * @return 形如 {@code DJ-20261210-0001}
     */
    public String next(LocalDate bizDate) {
        return delegate.next(SEQ_KEY, PREFIX, LABEL, bizDate);
    }
}
