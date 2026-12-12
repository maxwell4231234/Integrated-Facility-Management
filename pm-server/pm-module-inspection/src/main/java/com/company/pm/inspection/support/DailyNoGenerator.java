package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * 按天归零的业务单号（任务号 {@code DJ-}、记录号 {@code JL-}）共用的取号逻辑。
 *
 * <p>序号取 {@link SeqService#next(String, LocalDate)}：{@code sys_seq} 一行一号、用日期判断是否重置，
 * 并发首次取号有 {@code DuplicateKeyException} 回退路径，不用自己做锁。
 *
 * <p><b>序号表是「从」、业务表是「主」。</b>{@code sys_seq} 只是个游标，它可能与真实数据脱节：
 * 从备份恢复、老库迁移、手工补数、导入历史数据，都会让 {@code cur_val} 落后于业务表里已经用掉的号。
 * 这时如果盲信游标，第一次插入就会撞唯一键。所以每次取号前先用 {@link Floor} 问一下
 * 「当天真正用到的最大号」，落后就一路推到它后面（只在这种情况下多花几次自增，正常路径仍只有一次）。
 *
 * <p>同一天超过 9999 条时 {@code %04d} 自然变 5 位、不截断，唯一键仍是单号本身，不会撞号。
 */
@Slf4j
public class DailyNoGenerator {

    /** 按天编号的日期段：{@code 20261210} */
    public static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    /** 当天已用最大序号；正常库返回 0，单测直接给常量 */
    @FunctionalInterface
    public interface Floor {
        long of(LocalDate date);
    }

    private final SeqService seqService;
    private final Floor floor;

    public DailyNoGenerator(SeqService seqService, Floor floor) {
        this.seqService = seqService;
        this.floor = floor;
    }

    /**
     * @param seqKey 序列键（{@code sys_seq.seq_key}）
     * @param prefix 单号前缀，如 {@code DJ-} / {@code JL-}
     * @param label  告警文案用的中文名，如「任务号」「记录号」
     * @param date   归零日期，不可为空
     */
    public String next(String seqKey, String prefix, String label, LocalDate date) {
        Objects.requireNonNull(date, "生成" + label + "必须给业务日");

        long seq = seqService.next(seqKey, date);
        long maxUsed = floor.of(date);
        if (seq <= maxUsed) {
            long start = seq;
            int guard = 0;
            while (seq <= maxUsed && guard++ < 2000) {
                seq = seqService.next(seqKey, date);
            }
            log.warn("{}游标落后于业务表（业务日 {}，游标 {} → 表现有最大 {}），已自动对齐到 {}",
                    label, date, start, maxUsed, seq);
        }
        return prefix + date.format(DAY) + "-" + String.format("%04d", seq);
    }
}
