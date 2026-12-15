package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 异常单号 {@code YC-yyyyMMdd-0001}，**按天归零**。
 *
 * <p>日期取<b>建单日</b>（记录提交日 / 人工上报日），口径同记录号（{@link InsRecordNoGenerator}）：
 * 单号只说明「这单是哪天立起来的」，补录昨天的任务今天提交时，异常单也落在今天。
 *
 * <p>唯一键 {@code uk_ins_issue_no} 兜底；取号与序号表对齐逻辑见 {@link DailyNoGenerator}。
 */
@Service
public class InsIssueNoGenerator {

    /** 序列键，与 {@code sys_seq.seq_key} 对应 */
    public static final String SEQ_KEY = "ins_issue_no";
    public static final String PREFIX = "YC-";
    public static final String LABEL = "异常单号";

    public static final DateTimeFormatter DAY = DailyNoGenerator.DAY;

    /** 当天已用最大序号；实现见 {@link InsIssueNoFloor}，单测直接给 0 */
    @FunctionalInterface
    public interface Floor extends DailyNoGenerator.Floor {
    }

    private final DailyNoGenerator delegate;

    public InsIssueNoGenerator(SeqService seqService, Floor floor) {
        this.delegate = new DailyNoGenerator(seqService, floor);
    }

    /**
     * @param bizDate 建单日，不可为空
     * @return 形如 {@code YC-20261215-0001}
     */
    public String next(LocalDate bizDate) {
        return delegate.next(SEQ_KEY, PREFIX, LABEL, bizDate);
    }
}
