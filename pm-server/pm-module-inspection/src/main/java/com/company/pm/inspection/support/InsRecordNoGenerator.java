package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 点检记录号 {@code JL-yyyyMMdd-0001}，**按天归零**。
 *
 * <p>日期取<b>提交日</b>（不是 {@code biz_date}）：记录是「什么时候做的这一步」的凭证，
 * 补录昨天的任务今天提交时，记录号落在今天才和审计日志对得上；任务号那边取业务日，
 * 两者口径不同是故意的。
 *
 * <p>唯一键 {@code uk_ins_record_no} 兜底；取号与序号表对齐逻辑见 {@link DailyNoGenerator}。
 */
@Service
public class InsRecordNoGenerator {

    /** 序列键，与 {@code sys_seq.seq_key} 对应 */
    public static final String SEQ_KEY = "ins_record_no";
    public static final String PREFIX = "JL-";
    public static final String LABEL = "记录号";

    public static final DateTimeFormatter DAY = DailyNoGenerator.DAY;

    /** 当天已用最大序号；实现见 {@link InsRecordNoFloor}，单测直接给 0 */
    @FunctionalInterface
    public interface Floor extends DailyNoGenerator.Floor {
    }

    private final DailyNoGenerator delegate;

    public InsRecordNoGenerator(SeqService seqService, Floor floor) {
        this.delegate = new DailyNoGenerator(seqService, floor);
    }

    /**
     * @param submitDate 提交日，不可为空
     * @return 形如 {@code JL-20261212-0001}
     */
    public String next(LocalDate submitDate) {
        return delegate.next(SEQ_KEY, PREFIX, LABEL, submitDate);
    }
}
