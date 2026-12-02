package com.company.pm.maintenance.service;

import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.vo.SchedulePreviewVo;
import com.company.pm.maintenance.entity.MntWork;
import com.company.pm.maintenance.mapper.MntWorkAttachMapper;
import com.company.pm.maintenance.mapper.MntWorkMapper;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 排程推算：周期 + 起始月 + 基准日 → 全年每一次作业的落点。
 *
 * 三条规则（与现场习惯一致）：
 *  · 半月：从起始月基准日起每 15 天一次，全年约 24 次，各月 1~3 次不等
 *  · 月度/季/半年/年：从起始月起按月间隔递推，日子固定为基准日
 *  · 日期一律钳制在当月最后一天内，2 月基准日 30 也不会算到 3 月
 */
@Service
public class MntScheduleService {

    private static final Logger log = LoggerFactory.getLogger(MntScheduleService.class);

    private final MntWorkMapper workMapper;
    private final MntWorkAttachMapper attachMapper;

    public MntScheduleService(MntWorkMapper workMapper, MntWorkAttachMapper attachMapper) {
        this.workMapper = workMapper;
        this.attachMapper = attachMapper;
    }

    /** 一个待落库的槽位：某月第 seq 次 */
    @Data
    public static class Slot {
        private final int month;
        private final int seq;
        private final String half;
        private final String code;
        private final LocalDate planDate;

        public Slot(int month, int seq, String half, String code, LocalDate planDate) {
            this.month = month;
            this.seq = seq;
            this.half = half == null ? "" : half;
            this.code = code;
            this.planDate = planDate;
        }
    }

    // ---------------------------------------------------------------- 推算

    public static int clampAnchor(Integer anchorDay) {
        int d = anchorDay == null ? MntConstants.DEFAULT_ANCHOR : anchorDay;
        return Math.max(1, Math.min(28, d));
    }

    public static int clampStartMonth(Integer startMonth) {
        int m = startMonth == null ? MntConstants.DEFAULT_START_MONTH : startMonth;
        return Math.max(1, Math.min(12, m));
    }

    /** 推算出全年每一次作业的日期（升序） */
    public List<LocalDate> generateDates(int year, String cycle, Integer startMonth, Integer anchorDay) {
        String c = MntConstants.isCycle(cycle) ? cycle : MntConstants.CYCLE_MONTH;
        int sm = clampStartMonth(startMonth);
        int ad = clampAnchor(anchorDay);
        List<LocalDate> out = new ArrayList<>();

        if (MntConstants.CYCLE_HALF.equals(c)) {
            LocalDate d = atDay(year, sm, ad);
            while (d.getYear() == year) {
                out.add(d);
                d = d.plusDays(15);
            }
            return out;
        }
        int step = MntConstants.CYCLE_STEP.getOrDefault(c, 1);
        if (step == 1) {
            for (int m = 1; m <= 12; m++) {
                out.add(atDay(year, m, ad));
            }
            return out;
        }
        for (int m = sm; m <= 12; m += step) {
            out.add(atDay(year, m, ad));
        }
        return out;
    }

    /** 把日期列表折算成槽位：同月多次按日期先后排 seq，并给出「上/中/下」 */
    public List<Slot> slotsFromDates(String cycle, List<LocalDate> dates) {
        Map<Integer, List<LocalDate>> byMonth = dates.stream()
                .collect(Collectors.groupingBy(LocalDate::getMonthValue,
                        java.util.TreeMap::new, Collectors.toList()));
        List<Slot> slots = new ArrayList<>();
        for (Map.Entry<Integer, List<LocalDate>> e : byMonth.entrySet()) {
            List<LocalDate> ds = e.getValue().stream().sorted().collect(Collectors.toList());
            int k = ds.size();
            for (int i = 1; i <= k; i++) {
                slots.add(new Slot(e.getKey(), i, MntConstants.halfLabel(k, i), cycle, ds.get(i - 1)));
            }
        }
        return slots;
    }

    // ---------------------------------------------------------------- 落库

    /**
     * 把槽位写入 mnt_work。
     *
     * scopeMonths 限定这次要重写哪些月：只在这些月里清理多余槽位，其它月不动，
     * 否则逐月调用会把别的月清空。同槽位就地更新，作业 id 不变，
     * 已完成状态、备注、现场照片都不会因为重排而丢失。
     *
     * @return 落库的作业条数
     */
    public int applySlots(Long itemId, int year, List<Slot> slots, Set<Integer> scopeMonths) {
        Set<Integer> scope = scopeMonths == null ? Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12) : scopeMonths;
        List<MntWork> exists = workMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MntWork>()
                .eq(MntWork::getYear, year).eq(MntWork::getItemId, itemId));
        Map<String, MntWork> byKey = new HashMap<>();
        for (MntWork w : exists) {
            byKey.put(w.getMonth() + "#" + w.getSeq(), w);
        }
        Set<String> newKeys = slots.stream().map(s -> s.getMonth() + "#" + s.getSeq()).collect(Collectors.toSet());

        List<Long> drop = exists.stream()
                .filter(w -> scope.contains(w.getMonth()) && !newKeys.contains(w.getMonth() + "#" + w.getSeq()))
                .map(MntWork::getId).collect(Collectors.toList());
        if (!drop.isEmpty()) {
            attachMapper.hardDeleteByWorkIds(drop);
            workMapper.hardDeleteByIds(drop);
        }

        int n = 0;
        for (Slot s : slots) {
            String key = s.getMonth() + "#" + s.getSeq();
            MntWork old = byKey.get(key);
            if (old == null) {
                MntWork w = new MntWork();
                w.setYear(year);
                w.setItemId(itemId);
                w.setMonth(s.getMonth());
                w.setSeq(s.getSeq());
                w.setHalf(s.getHalf());
                w.setCycleCode(s.getCode());
                w.setPlanDate(s.getPlanDate());
                w.setStatus(MntConstants.STATUS_PENDING);
                w.setNote("");
                w.setInspector("");
                w.setWorkOrder("");
                workMapper.insert(w);
            } else if (!Objects.equals(old.getPlanDate(), s.getPlanDate())
                    || !Objects.equals(old.getCycleCode(), s.getCode())
                    || !Objects.equals(old.getHalf(), s.getHalf())) {
                old.setPlanDate(s.getPlanDate());
                old.setCycleCode(s.getCode());
                old.setHalf(s.getHalf());
                workMapper.updateById(old);
            }
            n++;
        }
        return n;
    }

    /** 整年重排：清理范围覆盖 1—12 月 */
    public int writeDates(Long itemId, int year, String cycle, Integer startMonth, Integer anchorDay) {
        List<LocalDate> dates = generateDates(year, cycle, startMonth, anchorDay);
        return applySlots(itemId, year, slotsFromDates(cycle, dates),
                Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));
    }

    /**
     * 手动改单格：半月固定拆 2 次（上/下），其余 1 次。
     * code 为空表示该月不排。
     */
    /**
     * 单格排「两次不同频次」：如 半月/季度 → 第 1 次按半月、第 2 次按季度。
     * 日期沿用单格已知口径：第 1 次落在基准日，第 2 次落在基准日 +15 天（钳到月末）。
     */
    public int syncCellCodes(Long itemId, int year, int month, List<String> codes, Integer anchorDay) {
        List<String> list = new ArrayList<>();
        for (String c : codes) {
            if (StringUtils.hasText(c) && MntConstants.isCycle(c)) {
                list.add(c);
            }
        }
        if (list.isEmpty()) {
            return syncCell(itemId, year, month, "", anchorDay);
        }
        if (list.size() == 1) {
            return syncCell(itemId, year, month, list.get(0), anchorDay);
        }
        int ad = anchorDay == null ? MntConstants.DEFAULT_ANCHOR : anchorDay;
        int last = YearMonth.of(year, month).lengthOfMonth();
        List<Slot> slots = new ArrayList<>();
        slots.add(new Slot(month, 1, "上", list.get(0), LocalDate.of(year, month, Math.min(ad, last))));
        slots.add(new Slot(month, 2, "下", list.get(1), LocalDate.of(year, month, Math.min(ad + 15, last))));
        return applySlots(itemId, year, slots, Set.of(month));
    }

    public int syncCell(Long itemId, int year, int month, String code, Integer anchorDay) {
        if (code == null || code.isBlank()) {
            List<MntWork> rows = workMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MntWork>()
                    .eq(MntWork::getYear, year).eq(MntWork::getItemId, itemId).eq(MntWork::getMonth, month));
            if (!rows.isEmpty()) {
                List<Long> ids = rows.stream().map(MntWork::getId).collect(Collectors.toList());
                attachMapper.hardDeleteByWorkIds(ids);
                workMapper.hardDeleteByIds(ids);
            }
            return 0;
        }
        int ad = clampAnchor(anchorDay);
        int last = YearMonth.of(year, month).lengthOfMonth();
        List<Slot> slots = new ArrayList<>();
        if (MntConstants.CYCLE_HALF.equals(code)) {
            slots.add(new Slot(month, 1, "上", code, LocalDate.of(year, month, Math.min(ad, last))));
            slots.add(new Slot(month, 2, "下", code, LocalDate.of(year, month, Math.min(ad + 15, last))));
        } else {
            slots.add(new Slot(month, 1, "", code, LocalDate.of(year, month, Math.min(ad, last))));
        }
        return applySlots(itemId, year, slots, Set.of(month));
    }

    // ---------------------------------------------------------------- 预览

    /** 给表单用的排程预览：日期清单 + 每月次数 + 空月提示 */
    public SchedulePreviewVo preview(int year, String cycle, Integer startMonth, Integer anchorDay) {
        List<LocalDate> dates = generateDates(year, cycle, startMonth, anchorDay);
        Map<Integer, Integer> byMonth = new LinkedHashMap<>();
        for (LocalDate d : dates) {
            byMonth.merge(d.getMonthValue(), 1, Integer::sum);
        }
        SchedulePreviewVo vo = new SchedulePreviewVo();
        vo.setYear(year);
        vo.setCount(dates.size());
        vo.setDates(dates.stream().map(LocalDate::toString).collect(Collectors.toList()));
        List<SchedulePreviewVo.MonthCount> months = new ArrayList<>();
        List<Integer> empty = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            Integer n = byMonth.get(m);
            months.add(new SchedulePreviewVo.MonthCount(m, n == null ? 0 : n));
            if (n == null) {
                empty.add(m);
            }
        }
        vo.setMonths(months);
        vo.setEmptyMonths(empty);
        return vo;
    }

    /** 批量：给一批项目整年重排（项目库「一键排程」） */
    public int autoScheduleAll(List<com.company.pm.maintenance.entity.MntItem> items, int year) {
        int total = 0;
        for (com.company.pm.maintenance.entity.MntItem it : items) {
            total += writeDates(it.getId(), year, it.getCycle(), it.getStartMonth(), it.getAnchorDay());
        }
        log.info("排程重算完成 year={} items={} works={}", year, items.size(), total);
        return total;
    }

    /** 项目被停用 / 删除后，清掉该年度尚未完成的作业，进行中的历史记录保留 */
    public int clearPending(Long itemId, int year) {
        List<MntWork> rows = workMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MntWork>()
                .eq(MntWork::getYear, year).eq(MntWork::getItemId, itemId)
                .ne(MntWork::getStatus, MntConstants.STATUS_DONE));
        if (rows.isEmpty()) {
            return 0;
        }
        List<Long> ids = rows.stream().map(MntWork::getId).collect(Collectors.toList());
        attachMapper.hardDeleteByWorkIds(ids);
        return workMapper.hardDeleteByIds(ids);
    }

    private static LocalDate atDay(int year, int month, int day) {
        return LocalDate.of(year, month, Math.min(day, YearMonth.of(year, month).lengthOfMonth()));
    }

    /** 该年度逾期未完成条数（只读统计，不落库） */
    public long countOverdue(int year, LocalDate today) {
        Long n = workMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MntWork>()
                .eq(MntWork::getYear, year)
                .lt(MntWork::getPlanDate, today)
                .notIn(MntWork::getStatus, MntConstants.STATUS_DONE, MntConstants.STATUS_CANCEL));
        return n == null ? 0 : n;
    }
}
