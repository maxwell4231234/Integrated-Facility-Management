package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * 点检任务号 {@code DJ-yyyyMMdd-0001}，**按天归零**。
 *
 * <p>序号取 {@link SeqService#next(String, LocalDate)}，{@code sys_seq} 一行一号、用日期判断是否重置，
 * 并发首次取号有 {@code DuplicateKeyException} 回退路径，不用自己做锁。
 *
 * <p>日期取自 {@code biz_date}（跨天班是窗口开始日），不是 {@code LocalDate.now()} ——
 * 否则凌晨 5 点生成「昨晚 22:00 的夜班任务」时，任务号会写成第二天，与业务日对不上。
 *
 * <p>序号超过 9999 时 {@code %04d} 自然变 5 位、不截断（{@code String.format} 不截断），
 * 唯一键 {@code uk_ins_task_no} 仍是 {task_no} 本身，不会撞号。
 *
 * <p><b>序号表是「从」、任务表是「主」。</b>{@code sys_seq} 只是一个游标，它可能与真实数据脱节：
 * 从备份恢复、老库迁移、手工补数、导入历史任务，都会让 {@code cur_val} 落后于
 * {@code ins_task} 里已经用掉的号。这时如果盲信游标，第一次插入就会撞
 * {@code uk_ins_task_no}，整批生成直接失败。所以每次取号前先用 {@link Floor}
 * 问一下「当天真正用到的最大号」，落后就一路推到它后面（只在这种情况下多花几次
 * {@code seq} 自增，正常路径仍然只有一次）。
 */
@Slf4j
@Service
public class InsTaskNoGenerator {

    /** 序列键，与 {@code sys_seq.seq_key} 对应 */
    public static final String SEQ_KEY = "ins_task_no";
    public static final String PREFIX = "DJ-";

    /** 20261210 */
    public static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    /** 当天已用最大序号；实现见 {@link InsTaskNoFloor}，单测直接给 0 */
    @FunctionalInterface
    public interface Floor {
        long of(LocalDate date);
    }

    private final SeqService seqService;
    private final Floor floor;

    public InsTaskNoGenerator(SeqService seqService, Floor floor) {
        this.seqService = seqService;
        this.floor = floor;
    }

    /**
     * @param bizDate 业务日，不可为空
     * @return 形如 {@code DJ-20261210-0001}
     */
    public String next(LocalDate bizDate) {
        Objects.requireNonNull(bizDate, "生成任务号必须给 bizDate");

        long seq = seqService.next(SEQ_KEY, bizDate);
        long maxUsed = floor.of(bizDate);
        if (seq <= maxUsed) {
            long start = seq;
            int guard = 0;
            while (seq <= maxUsed && guard++ < 2000) {
                seq = seqService.next(SEQ_KEY, bizDate);
            }
            log.warn("任务号游标落后于任务表（业务日 {}，游标 {} → 任务表现有最大 {}），已自动对齐到 {}",
                    bizDate, start, maxUsed, seq);
        }
        return PREFIX + bizDate.format(DAY) + "-" + String.format("%04d", seq);
    }
}
