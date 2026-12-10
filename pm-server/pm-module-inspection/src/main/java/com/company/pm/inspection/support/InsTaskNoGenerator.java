package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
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
 */
@Service
public class InsTaskNoGenerator {

    /** 序列键，与 {@code sys_seq.seq_key} 对应 */
    static final String SEQ_KEY = "ins_task_no";

    /** 20261210 */
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final SeqService seqService;

    public InsTaskNoGenerator(SeqService seqService) {
        this.seqService = seqService;
    }

    /**
     * @param bizDate 业务日，不可为空
     * @return 形如 {@code DJ-20261210-0001}
     */
    public String next(LocalDate bizDate) {
        Objects.requireNonNull(bizDate, "生成任务号必须给 bizDate");
        long seq = seqService.next(SEQ_KEY, bizDate);
        return "DJ-" + bizDate.format(DAY) + "-" + String.format("%04d", seq);
    }
}
