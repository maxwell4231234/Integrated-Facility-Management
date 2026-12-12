package com.company.pm.inspection.support;

import com.company.pm.common.seq.SeqService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 记录号 {@code JL-yyyyMMdd-0001}。
 *
 * <p>记录号与任务号共用 {@link DailyNoGenerator} 的取号逻辑，这里只钉三件记录号特有的事：
 * <ol>
 *   <li>前缀是 {@code JL-}、按<b>提交日</b>归零</li>
 *   <li>序号表落后于记录表时自动对齐（恢复库 / 补数的库上，第一条提交不能撞唯一键）</li>
 *   <li>序列键与任务号分开（{@code ins_record_no} vs {@code ins_task_no}），互不干扰</li>
 * </ol>
 */
class InsRecordNoGeneratorTest {

    /** 单测不连库：记录表现有最大号一律 0 */
    private static final InsRecordNoGenerator.Floor NO_FLOOR = d -> 0L;

    /** 与 SeqServiceImpl 同语义：同 key 同日期递增，换日期归零 */
    private static final class FakeSeq implements SeqService {
        private final Map<String, LocalDate> dates = new HashMap<>();
        private final Map<String, Long> vals = new HashMap<>();

        @Override
        public long next(String key, LocalDate date) {
            if (!date.equals(dates.get(key))) {
                dates.put(key, date);
                vals.put(key, 1L);
            } else {
                vals.merge(key, 1L, Long::sum);
            }
            return vals.get(key);
        }
    }

    @Test
    @DisplayName("格式：JL-yyyyMMdd-0001，序号补零到 4 位")
    void format() {
        InsRecordNoGenerator gen = new InsRecordNoGenerator(new FakeSeq(), NO_FLOOR);
        assertEquals("JL-20261212-0001", gen.next(LocalDate.of(2026, 12, 12)));
    }

    @Test
    @DisplayName("同一天连取：0001 / 0002 / 0003；跨日归零")
    void incrementsAndResets() {
        InsRecordNoGenerator gen = new InsRecordNoGenerator(new FakeSeq(), NO_FLOOR);
        LocalDate d = LocalDate.of(2026, 12, 12);
        assertEquals("JL-20261212-0001", gen.next(d));
        assertEquals("JL-20261212-0002", gen.next(d));
        assertEquals("JL-20261212-0003", gen.next(d));
        assertEquals("JL-20261213-0001", gen.next(LocalDate.of(2026, 12, 13)));
    }

    @Test
    @DisplayName("序号表落后于记录表（恢复备份 / 补数）：自动跳到已用号段之后")
    void catchesUpWhenSeqBehind() {
        InsRecordNoGenerator gen = new InsRecordNoGenerator(new FakeSeq(), d -> 7L);
        LocalDate d = LocalDate.of(2026, 12, 12);
        assertEquals("JL-20261212-0008", gen.next(d));
        assertEquals("JL-20261212-0009", gen.next(d));
    }

    @Test
    @DisplayName("对齐只按当天算：换一天仍从 0001 起")
    void floorIsPerDay() {
        LocalDate d12 = LocalDate.of(2026, 12, 12);
        InsRecordNoGenerator gen = new InsRecordNoGenerator(new FakeSeq(), d -> d.equals(d12) ? 3L : 0L);
        assertEquals("JL-20261212-0004", gen.next(d12));
        assertEquals("JL-20261213-0001", gen.next(LocalDate.of(2026, 12, 13)));
    }

    @Test
    @DisplayName("不给提交日直接报错，别静默用 now() 顶替")
    void nullDateRejected() {
        InsRecordNoGenerator gen = new InsRecordNoGenerator(new FakeSeq(), NO_FLOOR);
        assertThrows(NullPointerException.class, () -> gen.next(null));
    }

    @Test
    @DisplayName("记录号与任务号各用各的序列键，互不吃号")
    void separateSeqKeysFromTaskNo() {
        FakeSeq seq = new FakeSeq();
        InsRecordNoGenerator rec = new InsRecordNoGenerator(seq, NO_FLOOR);
        InsTaskNoGenerator task = new InsTaskNoGenerator(seq, d -> 0L);
        LocalDate d = LocalDate.of(2026, 12, 12);

        assertEquals("JL-20261212-0001", rec.next(d));
        assertEquals("DJ-20261212-0001", task.next(d));
        assertEquals("JL-20261212-0002", rec.next(d));
        assertEquals("DJ-20261212-0002", task.next(d));
        assertTrue(InsRecordNoGenerator.SEQ_KEY.equals("ins_record_no"));
    }
}
