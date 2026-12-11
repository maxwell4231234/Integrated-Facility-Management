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
 * 任务号格式与按天归零。{@code SeqService} 的实现靠数据库行锁，这里用内存版替身，
 * 只验「日期前缀取 biz_date」和「跨日从头开始」这两件业务上必须保证的事。
 */
class InsTaskNoGeneratorTest {

    /** 单测不连库：任务表现有最大号一律 0 */
    private static final InsTaskNoGenerator.Floor NO_FLOOR = d -> 0L;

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
    @DisplayName("格式：DJ-yyyyMMdd-0001，序号补零到 4 位")
    void format() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        assertEquals("DJ-20261210-0001", gen.next(LocalDate.of(2026, 12, 10)));
    }

    @Test
    @DisplayName("同一天连取：0001 / 0002 / 0003")
    void incrementsWithinDay() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        LocalDate day = LocalDate.of(2026, 12, 10);
        assertEquals("DJ-20261210-0001", gen.next(day));
        assertEquals("DJ-20261210-0002", gen.next(day));
        assertEquals("DJ-20261210-0003", gen.next(day));
    }

    @Test
    @DisplayName("跨日归零：12-11 的第一条回到 0001")
    void resetsNextDay() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        gen.next(LocalDate.of(2026, 12, 10));
        gen.next(LocalDate.of(2026, 12, 10));
        assertEquals("DJ-20261211-0001", gen.next(LocalDate.of(2026, 12, 11)));
        assertEquals("DJ-20261211-0002", gen.next(LocalDate.of(2026, 12, 11)));
    }

    @Test
    @DisplayName("跨年也照归零，日期前缀跟着走")
    void resetsAcrossYear() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        gen.next(LocalDate.of(2026, 12, 31));
        assertEquals("DJ-20270101-0001", gen.next(LocalDate.of(2027, 1, 1)));
    }

    @Test
    @DisplayName("超过 9999 不截断，自然变 5 位（唯一键仍成立）")
    void beyondFourDigits() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        LocalDate day = LocalDate.of(2026, 12, 10);
        String last = null;
        for (int i = 1; i <= 10000; i++) {
            last = gen.next(day);
        }
        assertEquals("DJ-20261210-10000", last);
        assertTrue(last.startsWith("DJ-20261210-"));
    }

    @Test
    @DisplayName("不给 bizDate 直接报错，别静默用 now() 顶替")
    void nullBizDateRejected() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), NO_FLOOR);
        assertThrows(NullPointerException.class, () -> gen.next(null));
    }

    @Test
    @DisplayName("序号表落后于任务表（恢复备份 / 手工造数）：自动跳过已用号段，不撞唯一键")
    void catchesUpWhenSeqBehind() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), d -> 5L);
        LocalDate day = LocalDate.of(2026, 12, 10);
        // 游标从 1 开始、任务表已用到 0005 → 第一条必须落在 0006
        assertEquals("DJ-20261210-0006", gen.next(day));
        // 对齐之后不再跳号
        assertEquals("DJ-20261210-0007", gen.next(day));
    }

    @Test
    @DisplayName("游标与任务表一致时不跳号（正常路径零额外开销）")
    void noJumpWhenAligned() {
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), d -> 0L);
        LocalDate day = LocalDate.of(2026, 12, 10);
        assertEquals("DJ-20261210-0001", gen.next(day));
        assertEquals("DJ-20261210-0002", gen.next(day));
    }

    @Test
    @DisplayName("对齐只按当天算：换一天仍从 0001 起")
    void floorIsPerDay() {
        LocalDate d10 = LocalDate.of(2026, 12, 10);
        InsTaskNoGenerator gen = new InsTaskNoGenerator(new FakeSeq(), d -> d.equals(d10) ? 5L : 0L);
        assertEquals("DJ-20261210-0006", gen.next(d10));
        assertEquals("DJ-20261211-0001", gen.next(LocalDate.of(2026, 12, 11)));
    }
}
