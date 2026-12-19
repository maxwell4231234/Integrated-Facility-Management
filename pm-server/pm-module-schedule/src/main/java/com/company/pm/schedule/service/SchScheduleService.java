package com.company.pm.schedule.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.CellSaveRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.request.SubstituteRequest;
import com.company.pm.schedule.dto.vo.MatrixVo;
import com.company.pm.schedule.dto.vo.ShiftVo;
import com.company.pm.schedule.entity.SchDemand;
import com.company.pm.schedule.entity.SchPost;
import com.company.pm.schedule.entity.SchSchedule;
import com.company.pm.schedule.entity.SchShift;
import com.company.pm.schedule.entity.SchStaff;
import com.company.pm.schedule.entity.SchVersion;
import com.company.pm.schedule.excel.ScheduleExportRow;
import com.company.pm.schedule.mapper.SchDemandMapper;
import com.company.pm.schedule.mapper.SchPostMapper;
import com.company.pm.schedule.mapper.SchScheduleMapper;
import com.company.pm.schedule.mapper.SchShiftMapper;
import com.company.pm.schedule.mapper.SchStaffMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 排班生成与月度排班表。
 *
 * <b>人数口径</b>：sch_demand（岗位 × 班次 × 星期）说了算。
 * <b>谁上</b>：同岗位的人按岗位休息规则（上X休Y / 月休N天 / 周末休）轮转，
 * 规则只影响<b>优先顺序</b>——一个人"应该休息"但当天缺人时仍可能被排上，否则
 * 「编制 5 人 + 月休 4 天 + 工作日要 5 人」这种配置会永远显示缺口。
 *
 * <b>请假</b>：请假的人当天直接空出，不自动拉人顶班；缺口进 gaps，请假的人进
 * pendingSubstitutes（待替岗），由调度点格子指定替岗人后再重算。
 */
@Service
public class SchScheduleService {

    private static final Logger log = LoggerFactory.getLogger(SchScheduleService.class);

    private final SchScheduleMapper scheduleMapper;
    private final SchStaffMapper staffMapper;
    private final SchPostMapper postMapper;
    private final SchShiftMapper shiftMapper;
    private final SchDemandMapper demandMapper;
    private final SchShiftService shiftService;
    private final SchVersionService versionService;
    private final ArchiveService archiveService;

    public SchScheduleService(SchScheduleMapper scheduleMapper, SchStaffMapper staffMapper,
                              SchPostMapper postMapper, SchShiftMapper shiftMapper,
                              SchDemandMapper demandMapper, SchShiftService shiftService,
                              SchVersionService versionService, ArchiveService archiveService) {
        this.scheduleMapper = scheduleMapper;
        this.staffMapper = staffMapper;
        this.postMapper = postMapper;
        this.shiftMapper = shiftMapper;
        this.demandMapper = demandMapper;
        this.shiftService = shiftService;
        this.versionService = versionService;
        this.archiveService = archiveService;
    }

    // ---------------------------------------------------------------- 月度排班表

    public MatrixVo matrix(Integer yearParam, Integer monthParam) {
        int year = SchConstants.requireYear(yearParam);
        int month = SchConstants.requireMonth(monthParam);
        int dayCount = SchConstants.daysInMonth(year, month);

        MatrixVo vo = new MatrixVo();
        vo.setYear(year);
        vo.setMonth(month);
        vo.setDayCount(dayCount);
        for (int d = 1; d <= dayCount; d++) {
            vo.getDays().add(d);
        }

        List<SchShift> shifts = shiftService.listActive();
        vo.setShifts(shiftService.toVos(shifts));
        Map<Long, ShiftVo> shiftMap = vo.getShifts().stream()
                .collect(Collectors.toMap(ShiftVo::getId, s -> s, (a, b) -> a));

        List<SchPost> posts = postMapper.selectList(new LambdaQueryWrapper<SchPost>()
                .orderByAsc(SchPost::getSortNo).orderByAsc(SchPost::getId));
        Map<Long, SchPost> postMap = posts.stream()
                .collect(Collectors.toMap(SchPost::getId, p -> p, (a, b) -> a));

        // 需求索引：postId:shiftId:weekday → 需要人数
        Map<String, Integer> demand = new HashMap<>();
        for (SchDemand d : demandMapper.selectList(null)) {
            demand.put(d.getPostId() + ":" + d.getShiftId() + ":" + d.getWeekday(),
                    d.getRequiredCount() == null ? 0 : d.getRequiredCount());
        }

        // 人员行：只取在职且未删除人员（@TableLogic 自动过滤 deleted=0），按岗位排序号
        List<SchStaff> staffs = staffMapper.selectList(new LambdaQueryWrapper<SchStaff>()
                .eq(SchStaff::getActive, 1)
                .orderByAsc(SchStaff::getSortNo).orderByAsc(SchStaff::getId));
        Set<Long> activeStaffIds = staffs.stream().map(SchStaff::getId).collect(Collectors.toSet());
        Map<Long, MatrixVo.RowVo> rowMap = new LinkedHashMap<>();
        Map<Long, List<SchStaff>> staffByPost = new HashMap<>();
        for (SchStaff s : staffs) {
            staffByPost.computeIfAbsent(s.getPostId(), k -> new ArrayList<>()).add(s);
            SchPost post = s.getPostId() == null ? null : postMap.get(s.getPostId());
            MatrixVo.RowVo row = new MatrixVo.RowVo();
            row.setStaffId(s.getId());
            row.setStaffName(s.getName());
            row.setPostId(s.getPostId());
            row.setPostName(post == null ? "-" : post.getName());
            row.setWorkDays(0);
            row.setSubstituteDays(0);
            row.setLeaveDays(0);
            if (post != null) {
                row.setRuleLabel(SchConstants.ruleLabel(post.getRuleType(), post.getCycleWork(),
                        post.getCycleRest(), post.getMonthRest(), post.getRestWeekdays()));
                row.setRestQuota(SchConstants.restQuotaDays(post.getRuleType(), post.getCycleWork(),
                        post.getCycleRest(), post.getMonthRest(), post.getRestWeekdays(), year, month));
                if (post.getSchedulable() != null && post.getSchedulable() == 0) {
                    row.setPostSchedulable("N");
                }
            }
            // 请假天数
            for (int d = 1; d <= dayCount; d++) {
                if (SchConstants.isOnLeave(s.getLeaveDates(), year, month, d)) {
                    row.setLeaveDays(row.getLeaveDays() + 1);
                }
            }
            rowMap.put(s.getId(), row);
        }

        // 岗位需求行 + 每天在岗/请假
        List<MatrixVo.PostRowVo> postRows = new ArrayList<>();
        Map<Long, MatrixVo.PostRowVo> postRowMap = new LinkedHashMap<>();
        for (SchPost p : posts) {
            if (p.getSchedulable() == null || p.getSchedulable() != 1) {
                continue;
            }
            MatrixVo.PostRowVo pr = new MatrixVo.PostRowVo();
            pr.setPostId(p.getId());
            pr.setPostName(p.getName());
            pr.setRuleLabel(SchConstants.ruleLabel(p.getRuleType(), p.getCycleWork(),
                    p.getCycleRest(), p.getMonthRest(), p.getRestWeekdays()));
            pr.setStaffCount(staffByPost.getOrDefault(p.getId(), List.of()).size());
            int[] perWeekday = new int[8];
            for (int d = 1; d <= dayCount; d++) {
                int wd = weekdayOf(year, month, d);
                int need = 0;
                for (SchShift s : shifts) {
                    int c = demand.getOrDefault(p.getId() + ":" + s.getId() + ":" + wd, 0);
                    perWeekday[wd] += c;
                    need += c;
                }
                pr.getNeedByDay().put(d, need);
                pr.getGotByDay().put(d, 0);
            }
            for (int wd = 1; wd <= 7; wd++) {
                pr.getDemandByWeekday().add(perWeekday[wd]);
            }
            int needDays = pr.getNeedByDay().values().stream().mapToInt(Integer::intValue).sum();
            pr.setMonthNeedPersonDays(needDays);
            pr.setMonthGotPersonDays(0);
            postRows.add(pr);
            postRowMap.put(p.getId(), pr);
        }
        vo.setPosts(postRows);

        // 明细：只统计在职未删人员的格子，停用/已删人员的旧格不计入在岗、缺口与总数
        List<SchSchedule> monthCells = scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .orderByAsc(SchSchedule::getDay));
        List<SchSchedule> cells = new ArrayList<>();
        for (SchSchedule c : monthCells) {
            if (activeStaffIds.contains(c.getStaffId())) {
                cells.add(c);
            }
        }
        Map<String, Integer> perShiftDay = new HashMap<>();
        Map<Long, Integer> substituteNamesNeeded = new HashMap<>();
        for (SchSchedule c : cells) {
            perShiftDay.merge(key(c.getPostId(), c.getShiftId(), c.getDay()), 1, Integer::sum);
            MatrixVo.PostRowVo pr = postRowMap.get(c.getPostId());
            if (pr != null) {
                pr.getGotByDay().merge(c.getDay(), 1, Integer::sum);
                pr.setMonthGotPersonDays(pr.getMonthGotPersonDays() + 1);
            }
            MatrixVo.RowVo row = rowMap.get(c.getStaffId());
            if (row == null) {
                continue;
            }
            ShiftVo shift = shiftMap.get(c.getShiftId());
            MatrixVo.CellVo cell = new MatrixVo.CellVo();
            cell.setDay(c.getDay());
            cell.setShiftId(c.getShiftId());
            cell.setShiftName(shift == null ? "-" : shift.getName());
            cell.setShortName(shift == null ? "?" : shift.getShortName());
            cell.setColor(shift == null ? "#c0c4cc" : shift.getColor());
            cell.setSource(c.getSource());
            cell.setIsSubstitute(c.getIsSubstitute() == null ? 0 : c.getIsSubstitute());
            cell.setSubstituteFor(c.getSubstituteFor());
            row.getCells().put(c.getDay(), cell);
            row.setWorkDays(row.getWorkDays() + 1);
            if (cell.getIsSubstitute() != null && cell.getIsSubstitute() == 1) {
                row.setSubstituteDays(row.getSubstituteDays() + 1);
                substituteNamesNeeded.put(c.getSubstituteFor(), 1);
            }
        }
        // 替岗对象姓名回填
        if (!substituteNamesNeeded.isEmpty()) {
            Map<Long, String> names = staffMapper.selectList(null).stream()
                    .collect(Collectors.toMap(SchStaff::getId, SchStaff::getName, (a, b) -> a));
            for (MatrixVo.RowVo row : rowMap.values()) {
                for (MatrixVo.CellVo cell : row.getCells().values()) {
                    if (cell.getSubstituteFor() != null) {
                        cell.setSubstituteForName(names.getOrDefault(cell.getSubstituteFor(), "-"));
                    }
                }
            }
        }
        // 倒班次数：相邻两个上班日班次不同即算一次（运行岗关注的核心指标）
        int totalSwitch = 0;
        Map<String, Integer> shiftDistribution = new LinkedHashMap<>();
        for (ShiftVo s : vo.getShifts()) {
            shiftDistribution.put(s.getName(), 0);
        }
        for (MatrixVo.RowVo row : rowMap.values()) {
            List<Map.Entry<Integer, MatrixVo.CellVo>> sorted = new ArrayList<>(row.getCells().entrySet());
            sorted.sort(Map.Entry.comparingByKey());
            int sw = 0;
            for (int i = 0; i < sorted.size(); i++) {
                Map.Entry<Integer, MatrixVo.CellVo> cur = sorted.get(i);
                if (cur.getValue().getShiftName() != null) {
                    shiftDistribution.merge(cur.getValue().getShiftName(), 1, Integer::sum);
                }
                if (i > 0 && cur.getKey() == sorted.get(i - 1).getKey() + 1
                        && !Objects.equals(cur.getValue().getShiftId(), sorted.get(i - 1).getValue().getShiftId())) {
                    sw++;
                }
            }
            row.setSwitchCount(sw);
            totalSwitch += sw;
        }
        vo.setRows(new ArrayList<>(rowMap.values()));

        // 班次均衡度：每个人在每个「本岗位有需求的班次」上的次数标准差，越小越均等
        Set<String> postShiftUsed = new HashSet<>();
        for (Map.Entry<String, Integer> e : demand.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0) {
                String[] k = e.getKey().split(":");
                postShiftUsed.add(k[0] + ":" + k[1]);
            }
        }
        List<Double> bal = new ArrayList<>();
        for (MatrixVo.RowVo row : rowMap.values()) {
            Map<Long, Integer> cnt = new HashMap<>();
            for (MatrixVo.CellVo c : row.getCells().values()) {
                cnt.merge(c.getShiftId(), 1, Integer::sum);
            }
            for (SchShift sh : shifts) {
                if (postShiftUsed.contains(row.getPostId() + ":" + sh.getId())) {
                    bal.add((double) cnt.getOrDefault(sh.getId(), 0));
                }
            }
        }
        double balMean = bal.isEmpty() ? 0 : bal.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double balSd = bal.isEmpty() ? 0 : Math.sqrt(bal.stream()
                .mapToDouble(v -> (v - balMean) * (v - balMean)).sum() / bal.size());

        // 岗位请假人名（按天）
        for (SchStaff s : staffs) {
            MatrixVo.PostRowVo pr = postRowMap.get(s.getPostId());
            if (pr == null) {
                continue;
            }
            for (int d = 1; d <= dayCount; d++) {
                if (SchConstants.isOnLeave(s.getLeaveDates(), year, month, d)) {
                    String old = pr.getLeaveByDay().get(d);
                    pr.getLeaveByDay().put(d, old == null ? s.getName() : old + "、" + s.getName());
                }
            }
        }

        // 缺口明细 + 待替岗
        List<MatrixVo.GapVo> gaps = new ArrayList<>();
        List<MatrixVo.LeaveVo> pending = new ArrayList<>();
        Map<Long, SchStaff> staffById = staffs.stream()
                .collect(Collectors.toMap(SchStaff::getId, s -> s, (a, b) -> a));
        for (SchPost p : posts) {
            if (p.getSchedulable() == null || p.getSchedulable() != 1) {
                continue;
            }
            MatrixVo.PostRowVo pr = postRowMap.get(p.getId());
            for (int d = 1; d <= dayCount; d++) {
                int wd = weekdayOf(year, month, d);
                String leaveNames = pr.getLeaveByDay().get(d);
                int dayGap = 0;
                for (SchShift s : shifts) {
                    int need = demand.getOrDefault(p.getId() + ":" + s.getId() + ":" + wd, 0);
                    if (need <= 0) {
                        continue;
                    }
                    int got = perShiftDay.getOrDefault(key(p.getId(), s.getId(), d), 0);
                    if (got >= need) {
                        continue;
                    }
                    MatrixVo.GapVo g = new MatrixVo.GapVo();
                    g.setDay(d);
                    g.setPostId(p.getId());
                    g.setPostName(p.getName());
                    g.setShiftId(s.getId());
                    g.setShiftName(s.getName());
                    g.setNeed(need);
                    g.setGot(got);
                    g.setGap(need - got);
                    g.setLeaveNames(leaveNames);
                    gaps.add(g);
                    dayGap += need - got;
                }
                if (dayGap > 0 && leaveNames != null) {
                    for (SchStaff s : staffByPost.getOrDefault(p.getId(), List.of())) {
                        if (!SchConstants.isOnLeave(s.getLeaveDates(), year, month, d)) {
                            continue;
                        }
                        MatrixVo.LeaveVo lv = new MatrixVo.LeaveVo();
                        lv.setDay(d);
                        lv.setPostId(p.getId());
                        lv.setPostName(p.getName());
                        lv.setStaffId(s.getId());
                        lv.setStaffName(s.getName());
                        lv.setGap(dayGap);
                        pending.add(lv);
                    }
                }
            }
        }
        vo.setGaps(gaps);
        vo.setPendingSubstitutes(pending);

        // 统计
        int needTotal = postRows.stream().mapToInt(MatrixVo.PostRowVo::getMonthNeedPersonDays).sum();
        int gotTotal = cells.size();
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("staffCount", vo.getRows().size());
        stats.put("activeStaffCount", vo.getRows().stream()
                .filter(r -> r.getPostSchedulable() == null).count());
        stats.put("dayCount", dayCount);
        stats.put("cellCount", cells.size());
        stats.put("needTotal", needTotal);
        stats.put("gotTotal", gotTotal);
        stats.put("gapCount", gaps.size());
        stats.put("gapPeople", gaps.stream().mapToInt(MatrixVo.GapVo::getGap).sum());
        stats.put("pendingSubstitute", pending.size());
        stats.put("substituteCount", vo.getRows().stream()
                .mapToInt(r -> r.getSubstituteDays() == null ? 0 : r.getSubstituteDays()).sum());
        stats.put("fillRate", needTotal == 0 ? "-" : Math.round(gotTotal * 100.0 / needTotal) + "%");
        stats.put("switchCount", totalSwitch);
        stats.put("avgSwitch", vo.getRows().isEmpty() ? 0
                : Math.round(totalSwitch * 100.0 / vo.getRows().size()) / 100.0);
        stats.put("shiftStdDev", Math.round(balSd * 100.0) / 100.0);
        stats.put("shiftDistribution", shiftDistribution);
        vo.setStats(stats);
        return vo;
    }

    private String key(Long postId, Long shiftId, int day) {
        return postId + ":" + shiftId + ":" + day;
    }

    private int weekdayOf(int year, int month, int day) {
        return LocalDate.of(year, month, day).getDayOfWeek().getValue();
    }

    // ---------------------------------------------------------------- 生成

    @Transactional
    public Map<String, Object> generate(GenerateRequest req) {
        int year = SchConstants.requireYear(req.getYear());
        int month = SchConstants.requireMonth(req.getMonth());
        int dayCount = SchConstants.daysInMonth(year, month);
        int maxContinuous = req.getMaxContinuous() == null
                ? SchConstants.DEFAULT_MAX_CONTINUOUS : Math.max(0, req.getMaxContinuous());
        int weeklyRest = req.getWeeklyRest() == null
                ? SchConstants.DEFAULT_WEEKLY_REST : Math.max(0, req.getWeeklyRest());
        boolean respectLeave = !Boolean.FALSE.equals(req.getRespectLeave());
        // 运行岗轮转三项：白/夜班均等、少倒班、跨月延续
        boolean balanceShifts = !Boolean.FALSE.equals(req.getBalanceShifts());
        int blockSize = req.getShiftBlockSize() == null || req.getShiftBlockSize() < 1
                ? SchConstants.DEFAULT_SHIFT_BLOCK_SIZE : Math.min(31, req.getShiftBlockSize());
        int carryOverDays = req.getCarryOverDays() == null
                ? SchConstants.DEFAULT_CARRY_OVER_DAYS : Math.max(0, Math.min(31, req.getCarryOverDays()));

        List<SchShift> shifts = pickShifts(req.getShiftIds());
        if (shifts.isEmpty()) {
            throw BizException.param("没有可参与排班的班次，请先在基础资料里维护班次");
        }
        List<SchPost> posts = pickPosts(req.getPostIds());
        if (posts.isEmpty()) {
            throw BizException.param("没有「参与排班」的岗位，请先在基础资料里打开岗位的参与排班开关");
        }

        // 需求索引：岗位 × 班次 × 星期
        Set<Long> shiftIds = shifts.stream().map(SchShift::getId).collect(Collectors.toSet());
        Map<Long, Map<Long, Map<Integer, Integer>>> demandTree = new HashMap<>();
        int demandTotal = 0;
        for (SchDemand d : demandMapper.selectList(null)) {
            if (!shiftIds.contains(d.getShiftId())) {
                continue;
            }
            demandTree.computeIfAbsent(d.getPostId(), k -> new HashMap<>())
                    .computeIfAbsent(d.getShiftId(), k -> new HashMap<>())
                    .put(d.getWeekday(), d.getRequiredCount() == null ? 0 : d.getRequiredCount());
            demandTotal += d.getRequiredCount() == null ? 0 : d.getRequiredCount();
        }
        if (demandTotal == 0) {
            throw BizException.param("所选岗位还没配置需求人数，请先到「基础资料 → 岗位」里按班次填写周一至周日需要几个人");
        }
        // 每个岗位实际用到的班次：只在这些班次之间轮换，单班岗位（如维修岗）不会被误算成倒班
        Map<Long, List<Long>> postShiftIds = new LinkedHashMap<>();
        for (SchPost p : posts) {
            List<Long> used = shifts.stream()
                    .filter(s -> demandTree.getOrDefault(p.getId(), Map.of()).containsKey(s.getId()))
                    .map(SchShift::getId).collect(Collectors.toList());
            postShiftIds.put(p.getId(), used.isEmpty()
                    ? shifts.stream().map(SchShift::getId).collect(Collectors.toList()) : used);
        }

        List<Long> scopedPostIds = posts.stream().map(SchPost::getId).collect(Collectors.toList());
        List<Long> scopedShiftIds = shifts.stream().map(SchShift::getId).collect(Collectors.toList());
        // 覆盖判断与删除都限定在本次所选「岗位 × 班次」范围，范围外的排班格原样保留
        Long existing = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .in(SchSchedule::getPostId, scopedPostIds)
                .in(SchSchedule::getShiftId, scopedShiftIds));
        if (existing != null && existing > 0 && !Boolean.TRUE.equals(req.getOverwrite())) {
            throw BizException.conflict(year + " 年 " + month + " 月所选岗位/班次已有 " + existing
                    + " 个排班格，重排会覆盖这些格子，请勾选「覆盖重排」");
        }
        int replaced = scheduleMapper.deleteScope(year, month, scopedPostIds, scopedShiftIds);

        // 人员池（按岗位分组，组内按排序号）
        List<SchStaff> allStaff = staffMapper.selectList(new LambdaQueryWrapper<SchStaff>()
                .eq(SchStaff::getActive, 1)
                .orderByAsc(SchStaff::getSortNo).orderByAsc(SchStaff::getId));
        Map<Long, List<SchStaff>> poolByPost = new LinkedHashMap<>();
        Map<Long, Integer> indexInPost = new HashMap<>();
        Map<Long, Integer> poolSize = new HashMap<>();
        Set<Long> scopedStaffIds = new HashSet<>();
        for (SchPost p : posts) {
            List<SchStaff> pool = allStaff.stream()
                    .filter(s -> p.getId().equals(s.getPostId()))
                    .collect(Collectors.toList());
            poolByPost.put(p.getId(), pool);
            poolSize.put(p.getId(), pool.size());
            for (int i = 0; i < pool.size(); i++) {
                indexInPost.put(pool.get(i).getId(), i);
                scopedStaffIds.add(pool.get(i).getId());
            }
        }

        // 范围外保留的排班格（同岗位未选班次等）计入当天占用与休息/连续出勤口径，避免同人同日被排两岗
        List<SchSchedule> retainedCells = scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month));
        Map<Integer, List<SchSchedule>> retainedByDay = new HashMap<>();
        Map<Long, List<SchSchedule>> retainedByStaff = new HashMap<>();
        for (SchSchedule c : retainedCells) {
            if (!scopedStaffIds.contains(c.getStaffId())) {
                continue;
            }
            retainedByDay.computeIfAbsent(c.getDay(), k -> new ArrayList<>()).add(c);
            retainedByStaff.computeIfAbsent(c.getStaffId(), k -> new ArrayList<>()).add(c);
        }

        // ---------------------------------------------------------------- 上月尾部：跨月延续
        LocalDate firstDay = LocalDate.of(year, month, 1);
        LocalDate prevLastDay = firstDay.minusDays(1);
        List<SchSchedule> prevCells = loadPreviousCells(firstDay, carryOverDays, scopedStaffIds);
        Map<Long, List<SchSchedule>> prevByStaff = new HashMap<>();
        for (SchSchedule c : prevCells) {
            prevByStaff.computeIfAbsent(c.getStaffId(), k -> new ArrayList<>()).add(c);
        }
        Map<Long, Set<LocalDate>> prevWorkedDates = new HashMap<>();
        Map<Long, Integer> carryContinuous = new HashMap<>();   // 上月最后连上几天（相对日 0,-1,…）
        Map<Long, Long> carryLastShift = new HashMap<>();
        Map<Long, Integer> carryBlockDays = new HashMap<>();    // 末尾同班次连续段
        Map<Long, Integer> carryLastDay = new HashMap<>();      // 上次上班的相对日，越小越久
        Map<Long, Integer> carryLastWorkRelDay = new HashMap<>();
        for (Long sid : scopedStaffIds) {
            List<SchSchedule> cells = prevByStaff.getOrDefault(sid, List.of());
            Set<LocalDate> dates = new HashSet<>();
            for (SchSchedule c : cells) {
                dates.add(LocalDate.of(c.getYear(), c.getMonth(), c.getDay()));
            }
            prevWorkedDates.put(sid, dates);
            int run = 0;
            LocalDate d = prevLastDay;
            while (dates.contains(d)) {
                run++;
                d = d.minusDays(1);
            }
            carryContinuous.put(sid, run);
            if (cells.isEmpty()) {
                carryLastDay.put(sid, -999);
                carryLastWorkRelDay.put(sid, Integer.MIN_VALUE);
                continue;
            }
            SchSchedule last = cells.get(cells.size() - 1);
            LocalDate lastDate = LocalDate.of(last.getYear(), last.getMonth(), last.getDay());
            carryLastShift.put(sid, last.getShiftId());
            int same = 0;
            for (int i = cells.size() - 1; i >= 0 && Objects.equals(cells.get(i).getShiftId(), last.getShiftId()); i--) {
                same++;
            }
            carryBlockDays.put(sid, Math.min(same, Math.max(0, blockSize - 1)));
            long ago = java.time.temporal.ChronoUnit.DAYS.between(lastDate, prevLastDay);
            carryLastDay.put(sid, -(int) ago);
            carryLastWorkRelDay.put(sid, -(int) ago);
        }

        // 轮转状态：每个人「当前应该上哪个班次」+ 已经上了几天这个班次
        Map<Long, Integer> curShiftIdx = new HashMap<>();
        Map<Long, Integer> curBlockDays = new HashMap<>();
        for (SchPost p : posts) {
            List<Long> used = postShiftIds.get(p.getId());
            int n = Math.max(1, used.size());
            for (SchStaff s : poolByPost.getOrDefault(p.getId(), List.of())) {
                Long last = carryLastShift.get(s.getId());
                int idx = last != null && used.contains(last) ? used.indexOf(last)
                        : indexInPost.getOrDefault(s.getId(), 0) % n;
                curShiftIdx.put(s.getId(), idx);
                curBlockDays.put(s.getId(), carryBlockDays.getOrDefault(s.getId(), 0));
            }
        }

        Map<Long, Integer> restQuota = new HashMap<>();
        for (SchPost p : posts) {
            int q = SchConstants.restQuotaDays(p.getRuleType(), p.getCycleWork(), p.getCycleRest(),
                    p.getMonthRest(), p.getRestWeekdays(), year, month);
            for (SchStaff s : poolByPost.getOrDefault(p.getId(), List.of())) {
                restQuota.put(s.getId(), q);
            }
        }

        Map<Long, Integer> assigned = new HashMap<>();
        Map<Long, Integer> lastDay = new HashMap<>();
        Map<Long, Set<Integer>> workedDays = new HashMap<>();   // 仅本月 1..dayCount（休息额度用）
        Map<Long, Set<Integer>> workedRel = new HashMap<>();    // 含上月 0,-1,…（连续上班用）
        Map<Long, Long> lastShiftOfStaff = new HashMap<>();
        Map<Long, Integer> lastWorkRelDay = new HashMap<>();
        for (Long sid : scopedStaffIds) {
            Set<Integer> rel = new HashSet<>();
            for (int i = 0; i < carryContinuous.getOrDefault(sid, 0); i++) {
                rel.add(-i);
            }
            workedRel.put(sid, rel);
            workedDays.put(sid, new HashSet<>());
            lastDay.put(sid, carryLastDay.getOrDefault(sid, -999));
            lastShiftOfStaff.put(sid, carryLastShift.get(sid));
            lastWorkRelDay.put(sid, carryLastWorkRelDay.getOrDefault(sid, Integer.MIN_VALUE));
        }
        for (Long sid : scopedStaffIds) {
            List<SchSchedule> kept = retainedByStaff.getOrDefault(sid, List.of());
            if (kept.isEmpty()) {
                continue;
            }
            Set<Integer> worked = workedDays.computeIfAbsent(sid, k -> new HashSet<>());
            Set<Integer> rel = workedRel.computeIfAbsent(sid, k -> new HashSet<>());
            for (SchSchedule c : kept) {
                worked.add(c.getDay());
                rel.add(c.getDay());
                assigned.merge(sid, 1, Integer::sum);
            }
        }
        // 每个人本月请假的日期集合
        Map<Long, Set<Integer>> leaveSet = new HashMap<>();
        for (List<SchStaff> pool : poolByPost.values()) {
            for (SchStaff s : pool) {
                Set<Integer> days = new HashSet<>();
                for (int d = 1; d <= dayCount; d++) {
                    if (SchConstants.isOnLeave(s.getLeaveDates(), year, month, d)) {
                        days.add(d);
                    }
                }
                leaveSet.put(s.getId(), days);
            }
        }
        Map<Long, Map<Long, Integer>> shiftAssigned = new HashMap<>();
        Map<Long, Integer> shiftTotal = new HashMap<>();

        List<MatrixVo.GapVo> gaps = new ArrayList<>();
        int created = 0;
        int needTotal = 0;
        int switchCount = 0;

        for (int day = 1; day <= dayCount; day++) {
            final int today = day;
            LocalDate date = LocalDate.of(year, month, day);
            int wd = weekdayOf(year, month, day);
            Set<Long> usedToday = new HashSet<>();
            for (SchSchedule rc : retainedByDay.getOrDefault(day, List.of())) {
                Long rsid = rc.getStaffId();
                usedToday.add(rsid);
                lastDay.put(rsid, day);
                lastShiftOfStaff.put(rsid, rc.getShiftId());
                lastWorkRelDay.put(rsid, day);
            }
            for (SchPost p : posts) {
                List<SchStaff> pool = poolByPost.getOrDefault(p.getId(), List.of());
                if (pool.isEmpty()) {
                    continue;
                }
                List<Long> usedShifts = postShiftIds.get(p.getId());
                int size = pool.size();
                for (SchShift shift : shifts) {
                    int need = demandTree.getOrDefault(p.getId(), Map.of())
                            .getOrDefault(shift.getId(), Map.of())
                            .getOrDefault(wd, 0);
                    if (need <= 0) {
                        continue;
                    }
                    needTotal += need;
                    final int shiftPos = usedShifts.indexOf(shift.getId());
                    List<SchStaff> candidates = new ArrayList<>();
                    for (SchStaff s : pool) {
                        if (usedToday.contains(s.getId())) {
                            continue;
                        }
                        int idx = indexInPost.getOrDefault(s.getId(), 0);
                        Set<Integer> myLeave = leaveSet.getOrDefault(s.getId(), Set.of());
                        if (respectLeave && myLeave.contains(day)) {
                            continue;
                        }
                        Set<Integer> worked = workedDays.computeIfAbsent(s.getId(), k -> new HashSet<>());
                        if (!continuousOk(workedRel.computeIfAbsent(s.getId(), k -> new HashSet<>()),
                                day, maxContinuous)) {
                            continue;
                        }
                        if (!weeklyRestOk(worked, date, weeklyRest,
                                prevWorkedDates.getOrDefault(s.getId(), Set.of()),
                                !prevByStaff.getOrDefault(s.getId(), List.of()).isEmpty())) {
                            continue;
                        }
                        int quota = restQuota.getOrDefault(s.getId(), 0);
                        if (quota > 0) {
                            int leaveBefore = (int) myLeave.stream().filter(x -> x < today).count();
                            int workedBefore = (int) worked.stream().filter(x -> x < today).count();
                            int rested = (day - 1) - workedBefore - leaveBefore;
                            if (quota - rested > dayCount - day) {
                                continue;
                            }
                        }
                        candidates.add(s);
                    }

                    Comparator<SchStaff> cmp = Comparator
                            .comparingInt((SchStaff s) -> {
                                int idx = indexInPost.getOrDefault(s.getId(), 0);
                                boolean shouldWork = balanceShifts || carryOverDays > 0
                                        ? SchConstants.ruleWorkOnDate(p.getRuleType(), p.getCycleWork(),
                                                p.getCycleRest(), p.getMonthRest(), p.getRestWeekdays(),
                                                date, idx, size)
                                        : SchConstants.ruleWorkOn(p.getRuleType(), p.getCycleWork(),
                                                p.getCycleRest(), p.getMonthRest(), p.getRestWeekdays(),
                                                year, month, today, idx, size);
                                return shouldWork ? 0 : 1;
                            });
                    if (balanceShifts) {
                        // ① 目标班次一致优先（把人固定在同一个班次块里，减少倒班）
                        // ② 块快满的人优先被"借用"，代价最小
                        // ③ 本月该班次上得少的人优先（白/中/夜在人与人之间也均等）
                        cmp = cmp.thenComparingInt(s -> Objects.equals(curShiftIdx.get(s.getId()), shiftPos) ? 0 : 1)
                                .thenComparingInt(s -> -curBlockDays.getOrDefault(s.getId(), 0))
                                .thenComparingInt(s -> shiftAssigned.getOrDefault(s.getId(), Map.of())
                                        .getOrDefault(shift.getId(), 0));
                    }
                    cmp = cmp.thenComparingInt(s -> assigned.getOrDefault(s.getId(), 0))
                            .thenComparingInt(s -> lastDay.getOrDefault(s.getId(), 0))
                            .thenComparingInt(s -> s.getSortNo() == null ? 0 : s.getSortNo())
                            .thenComparing(SchStaff::getId);
                    candidates.sort(cmp);

                    int got = 0;
                    for (SchStaff s : candidates) {
                        if (got >= need) {
                            break;
                        }
                        SchSchedule row = new SchSchedule();
                        row.setYear(year);
                        row.setMonth(month);
                        row.setDay(day);
                        row.setStaffId(s.getId());
                        row.setPostId(s.getPostId());
                        row.setShiftId(shift.getId());
                        row.setStatus(SchConstants.STATUS_WORK);
                        row.setSource(SchConstants.SOURCE_AUTO);
                        row.setIsSubstitute(0);
                        scheduleMapper.insert(row);

                        Long sid = s.getId();
                        workedDays.computeIfAbsent(sid, k -> new HashSet<>()).add(day);
                        workedRel.computeIfAbsent(sid, k -> new HashSet<>()).add(day);
                        assigned.merge(sid, 1, Integer::sum);
                        lastDay.put(sid, day);
                        usedToday.add(sid);
                        shiftAssigned.computeIfAbsent(sid, k -> new HashMap<>())
                                .merge(shift.getId(), 1, Integer::sum);
                        shiftTotal.merge(shift.getId(), 1, Integer::sum);

                        // 倒班 = 相邻两个上班日班次不同（含上月最后一天 → 本月 1 号的跨月边界）
                        Long before = lastShiftOfStaff.get(sid);
                        int beforeDay = lastWorkRelDay.getOrDefault(sid, Integer.MIN_VALUE);
                        if (before != null && day == beforeDay + 1 && !Objects.equals(before, shift.getId())) {
                            switchCount++;
                        }
                        lastShiftOfStaff.put(sid, shift.getId());
                        lastWorkRelDay.put(sid, day);

                        if (balanceShifts) {
                            int bd = curBlockDays.getOrDefault(sid, 0) + 1;
                            if (!Objects.equals(curShiftIdx.get(sid), shiftPos)) {
                                curShiftIdx.put(sid, shiftPos < 0 ? 0 : shiftPos);
                                bd = 1;
                            }
                            if (bd >= blockSize) {
                                int n = Math.max(1, usedShifts.size());
                                curShiftIdx.put(sid, (curShiftIdx.get(sid) + 1) % n);
                                bd = 0;
                            }
                            curBlockDays.put(sid, bd);
                        }
                        got++;
                        created++;
                    }
                    if (got < need) {
                        StringBuilder leaveNames = new StringBuilder();
                        for (SchStaff s : pool) {
                            if (SchConstants.isOnLeave(s.getLeaveDates(), year, month, day)) {
                                leaveNames.append(leaveNames.length() == 0 ? "" : "、").append(s.getName());
                            }
                        }
                        MatrixVo.GapVo g = new MatrixVo.GapVo();
                        g.setDay(day);
                        g.setPostId(p.getId());
                        g.setPostName(p.getName());
                        g.setShiftId(shift.getId());
                        g.setShiftName(shift.getName());
                        g.setNeed(need);
                        g.setGot(got);
                        g.setGap(need - got);
                        g.setLeaveNames(leaveNames.length() == 0 ? null : leaveNames.toString());
                        gaps.add(g);
                    }
                }
            }
        }

        int gapPeople = gaps.stream().mapToInt(MatrixVo.GapVo::getGap).sum();
        // 班次均衡度：把每个人在每个班次上的次数拉平看标准差，越小越均等
        List<Double> balanceValues = new ArrayList<>();
        for (SchPost p : posts) {
            for (SchStaff s : poolByPost.getOrDefault(p.getId(), List.of())) {
                Map<Long, Integer> cnt = shiftAssigned.getOrDefault(s.getId(), Map.of());
                for (Long sh : postShiftIds.getOrDefault(p.getId(), List.of())) {
                    balanceValues.add((double) cnt.getOrDefault(sh, 0));
                }
            }
        }
        double mean = balanceValues.isEmpty() ? 0
                : balanceValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double sd = balanceValues.isEmpty() ? 0 : Math.sqrt(balanceValues.stream()
                .mapToDouble(v -> (v - mean) * (v - mean)).sum() / balanceValues.size());
        Map<String, Integer> distribution = new LinkedHashMap<>();
        for (SchShift s : shifts) {
            distribution.put(s.getName(), shiftTotal.getOrDefault(s.getId(), 0));
        }
        Map<String, Object> rotation = new LinkedHashMap<>();
        rotation.put("balanceShifts", balanceShifts);
        rotation.put("shiftBlockSize", blockSize);
        rotation.put("carryOverDays", carryOverDays);
        rotation.put("carryOverApplied", !prevCells.isEmpty());
        rotation.put("carryOverCells", prevCells.size());
        rotation.put("switchCount", switchCount);
        rotation.put("avgSwitch", scopedStaffIds.isEmpty() ? 0
                : Math.round(switchCount * 100.0 / scopedStaffIds.size()) / 100.0);
        rotation.put("shiftStdDev", Math.round(sd * 100.0) / 100.0);
        rotation.put("shiftDistribution", distribution);

        String summary = String.format("自动生成 %d 年 %d 月排班：%d 个班次，需求 %d 人次%s",
                year, month, created, needTotal,
                gaps.isEmpty() ? "" : "，缺人 " + gaps.size() + " 处（缺 " + gapPeople + " 人次）");
        if (balanceShifts) {
            summary += String.format("；倒班 %d 次（人均 %.2f）", switchCount,
                    scopedStaffIds.isEmpty() ? 0 : switchCount * 1.0 / scopedStaffIds.size());
        }
        SchVersion version = versionService.snapshot(year, month, SchConstants.ACTION_SAVE, summary);
        AuditContext.setTargetId(version.getId());

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("created", created);
        ret.put("replaced", replaced);
        ret.put("versionId", version.getId());
        ret.put("versionNo", version.getVersionNo());
        ret.put("needPersonDays", needTotal);
        ret.put("staffCount", allStaff.stream()
                .filter(s -> posts.stream().anyMatch(p -> p.getId().equals(s.getPostId())))
                .count());
        ret.put("postCount", posts.size());
        ret.put("shiftCount", shifts.size());
        ret.put("gapCount", gaps.size());
        ret.put("gapPeople", gapPeople);
        ret.put("gaps", gaps.size() > 60 ? gaps.subList(0, 60) : gaps);
        ret.put("rotation", rotation);
        ret.put("message", summary);
        return ret;
    }

    /**
     * 读取「本月 1 号之前 days 天」的历史排班明细，按日期升序。
     * 只查参与本次生成的人员，最多跨两个月（days ≤ 31）。
     */
    private List<SchSchedule> loadPreviousCells(LocalDate firstDay, int days, Set<Long> staffIds) {
        if (days <= 0 || staffIds.isEmpty()) {
            return List.of();
        }
        LocalDate from = firstDay.minusDays(days);
        Set<String> ymPairs = new LinkedHashSet<>();
        for (LocalDate d = from; d.isBefore(firstDay); d = d.plusDays(1)) {
            ymPairs.add(d.getYear() + "-" + d.getMonthValue());
        }
        List<SchSchedule> all = new ArrayList<>();
        for (String ym : ymPairs) {
            String[] parts = ym.split("-");
            all.addAll(scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                    .eq(SchSchedule::getYear, Integer.parseInt(parts[0]))
                    .eq(SchSchedule::getMonth, Integer.parseInt(parts[1]))
                    .in(SchSchedule::getStaffId, staffIds)));
        }
        all.removeIf(r -> {
            LocalDate d = LocalDate.of(r.getYear(), r.getMonth(), r.getDay());
            return d.isBefore(from) || !d.isBefore(firstDay);
        });
        all.sort(Comparator.comparing(r -> LocalDate.of(r.getYear(), r.getMonth(), r.getDay())));
        return all;
    }

    private List<SchShift> pickShifts(List<Long> ids) {
        List<SchShift> all = shiftService.listActive();
        if (ids == null || ids.isEmpty()) {
            return all;
        }
        Set<Long> want = new HashSet<>(ids);
        return all.stream().filter(s -> want.contains(s.getId())).collect(Collectors.toList());
    }

    private List<SchPost> pickPosts(List<Long> ids) {
        List<SchPost> all = postMapper.selectList(new LambdaQueryWrapper<SchPost>()
                .eq(SchPost::getSchedulable, 1)
                .orderByAsc(SchPost::getSortNo).orderByAsc(SchPost::getId));
        if (ids == null || ids.isEmpty()) {
            return all;
        }
        Set<Long> want = new HashSet<>(ids);
        return all.stream().filter(p -> want.contains(p.getId())).collect(Collectors.toList());
    }

    /** 连续上班上限：从 day-1 往前数已经连着上了几天 */
    private boolean continuousOk(Set<Integer> worked, int day, int maxContinuous) {
        if (maxContinuous <= 0) {
            return true;
        }
        int count = 0;
        int d = day - 1;
        while (worked.contains(d)) {
            count++;
            d--;
        }
        return count < maxContinuous;
    }

    /** 每周休息下限：月初那一周会跨到上月，有上月数据时把它一起算进来 */
    private boolean weeklyRestOk(Set<Integer> worked, LocalDate date, int weeklyRest,
                                 Set<LocalDate> prevWorked, boolean hasPrevData) {
        if (weeklyRest <= 0) {
            return true;
        }
        LocalDate monday = date.with(DayOfWeek.MONDAY);
        int inMonth = 0;
        int workedInWeek = 0;
        for (int i = 0; i < 7; i++) {
            LocalDate d = monday.plusDays(i);
            if (d.getYear() == date.getYear() && d.getMonthValue() == date.getMonthValue()) {
                inMonth++;
                if (worked.contains(d.getDayOfMonth())) {
                    workedInWeek++;
                }
            } else if (hasPrevData) {
                inMonth++;
                if (prevWorked.contains(d)) {
                    workedInWeek++;
                }
            }
        }
        if (inMonth < 7) {
            return true;
        }
        return workedInWeek + 1 <= 7 - weeklyRest;
    }

    // ---------------------------------------------------------------- 手工调整

    /** 换班 / 置休。返回 message 与可选的 warning（连续上班超限只提醒，不拦）；改前拍版本快照可回滚。 */
    @Transactional
    public Map<String, Object> saveCell(CellSaveRequest req) {
        int year = SchConstants.requireYear(req.getYear());
        int month = SchConstants.requireMonth(req.getMonth());
        int dayCount = SchConstants.daysInMonth(year, month);
        if (req.getDay() == null || req.getDay() < 1 || req.getDay() > dayCount) {
            throw BizException.param(month + " 月只有 " + dayCount + " 天");
        }
        SchStaff staff = staffMapper.selectById(req.getStaffId());
        if (staff == null) {
            throw BizException.notFound("人员不存在或已删除");
        }
        if (staff.getActive() == null || staff.getActive() != 1) {
            throw BizException.param("该人员已停用，不能排班");
        }
        if (staff.getPostId() == null || postMapper.selectById(staff.getPostId()) == null) {
            throw BizException.param("人员所属岗位不存在或已删除，请先维护岗位");
        }
        SchSchedule existing = scheduleMapper.selectOne(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .eq(SchSchedule::getDay, req.getDay()).eq(SchSchedule::getStaffId, req.getStaffId())
                .last("LIMIT 1"));

        Map<String, Object> ret = new LinkedHashMap<>();
        if (req.getShiftId() == null) {
            if (existing == null) {
                ret.put("message", "这一天本来就没排班");
                return ret;
            }
            String summary = "手工置休前快照：" + staff.getName() + " " + month + "-" + req.getDay()
                    + "（操作人：" + versionService.currentUserName() + "）";
            SchVersion version = versionService.snapshot(year, month, SchConstants.ACTION_SAVE, summary);
            scheduleMapper.deleteCell(year, month, req.getDay(), req.getStaffId());
            AuditContext.setTargetId(existing.getId());
            ret.put("versionId", version.getId());
            ret.put("versionNo", version.getVersionNo());
            ret.put("cellId", existing.getId());
            ret.put("message", staff.getName() + " " + month + "-" + req.getDay() + " 已置休");
            return ret;
        }

        SchShift shift = shiftService.getEntity(req.getShiftId());
        if (shift.getActive() == null || shift.getActive() != 1) {
            throw BizException.param("班次「" + shift.getName() + "」已停用，不能排班");
        }
        if (SchConstants.isOnLeave(staff.getLeaveDates(), year, month, req.getDay())) {
            throw BizException.conflict(staff.getName() + " 在 " + month + "-" + req.getDay()
                    + " 已登记请假，不能排班；如需排班请先修改人员请假日期");
        }
        if (existing != null && existing.getShiftId().equals(req.getShiftId())) {
            ret.put("message", "没有变化");
            return ret;
        }
        String summary = "手工" + (existing == null ? "排班" : "换班") + "前快照：" + staff.getName()
                + " " + month + "-" + req.getDay() + " " + shift.getName()
                + "（操作人：" + versionService.currentUserName() + "）";
        SchVersion version = versionService.snapshot(year, month, SchConstants.ACTION_SAVE, summary);
        Long cellId;
        if (existing != null) {
            // 用显式 UpdateWrapper 清掉 substitute_for（updateById 默认忽略 null）
            scheduleMapper.update(null, new LambdaUpdateWrapper<SchSchedule>()
                    .eq(SchSchedule::getId, existing.getId())
                    .set(SchSchedule::getShiftId, req.getShiftId())
                    .set(SchSchedule::getSource, SchConstants.SOURCE_MANUAL)
                    .set(SchSchedule::getIsSubstitute, 0)
                    .set(SchSchedule::getSubstituteFor, null));
            cellId = existing.getId();
        } else {
            SchSchedule row = new SchSchedule();
            row.setYear(year);
            row.setMonth(month);
            row.setDay(req.getDay());
            row.setStaffId(req.getStaffId());
            row.setPostId(staff.getPostId());
            row.setShiftId(req.getShiftId());
            row.setStatus(SchConstants.STATUS_WORK);
            row.setSource(SchConstants.SOURCE_MANUAL);
            row.setIsSubstitute(0);
            scheduleMapper.insert(row);
            cellId = row.getId();
        }
        AuditContext.setTargetId(cellId);
        ret.put("versionId", version.getId());
        ret.put("versionNo", version.getVersionNo());
        ret.put("cellId", cellId);
        ret.put("message", staff.getName() + " " + month + "-" + req.getDay() + " 已排 " + shift.getName());

        int continuous = continuousDays(year, month, req.getDay(), req.getStaffId());
        if (continuous >= 7) {
            ret.put("warning", staff.getName() + " 从上一个休息日算起已连续上班 " + continuous + " 天，请确认是否需要补休");
        }
        return ret;
    }

    // ---------------------------------------------------------------- 替岗

    /**
     * 替岗：被替人当天的班由另一个人顶。
     * 被替人本来有格子就删掉（人不在岗了），替岗人的格子记 substituteFor + isSubstitute=1。
     * 目标格（岗位 × 班次 × 星期需求）必须存在，班次必须与被替人格子一致；改前拍版本快照。
     */
    @Transactional
    public Map<String, Object> substitute(SubstituteRequest req) {
        int year = SchConstants.requireYear(req.getYear());
        int month = SchConstants.requireMonth(req.getMonth());
        int dayCount = SchConstants.daysInMonth(year, month);
        if (req.getDay() == null || req.getDay() < 1 || req.getDay() > dayCount) {
            throw BizException.param(month + " 月只有 " + dayCount + " 天");
        }
        SchStaff target = staffMapper.selectById(req.getStaffId());
        if (target == null) {
            throw BizException.notFound("被替岗的人员不存在或已删除");
        }
        if (target.getActive() == null || target.getActive() != 1) {
            throw BizException.param("被替岗人员已停用，不能安排替岗");
        }
        SchStaff sub = staffMapper.selectById(req.getSubstituteStaffId());
        if (sub == null) {
            throw BizException.notFound("替岗人员不存在或已删除");
        }
        if (sub.getActive() == null || sub.getActive() != 1) {
            throw BizException.param("替岗人员已停用，不能安排替岗");
        }
        if (sub.getId().equals(target.getId())) {
            throw BizException.param("被替人和替岗人不能是同一个人");
        }
        if (SchConstants.isOnLeave(sub.getLeaveDates(), year, month, req.getDay())) {
            throw BizException.conflict(sub.getName() + " 在 " + month + "-" + req.getDay() + " 也请假了，换个人");
        }

        SchSchedule targetCell = scheduleMapper.selectOne(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .eq(SchSchedule::getDay, req.getDay()).eq(SchSchedule::getStaffId, target.getId())
                .last("LIMIT 1"));
        SchSchedule subCell = scheduleMapper.selectOne(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .eq(SchSchedule::getDay, req.getDay()).eq(SchSchedule::getStaffId, sub.getId())
                .last("LIMIT 1"));

        Long shiftId = req.getShiftId();
        if (targetCell != null) {
            if (shiftId != null && !shiftId.equals(targetCell.getShiftId())) {
                SchShift targetShift = shiftMapper.selectById(targetCell.getShiftId());
                throw BizException.param("被替人当天排的是「" + (targetShift == null ? "-" : targetShift.getName())
                        + "」，替岗班次必须与目标格一致");
            }
            shiftId = targetCell.getShiftId();
        }
        if (shiftId == null) {
            throw BizException.param("请选择替的是哪个班次");
        }
        SchShift shift = shiftService.getEntity(shiftId);
        if (shift.getActive() == null || shift.getActive() != 1) {
            throw BizException.param("班次「" + shift.getName() + "」已停用，不能安排替岗");
        }

        Long coveredPostId = targetCell != null && targetCell.getPostId() != null
                ? targetCell.getPostId()
                : (target.getPostId() == null ? sub.getPostId() : target.getPostId());
        if (coveredPostId == null) {
            throw BizException.param("被替人和替岗人都没有所属岗位，不能安排替岗");
        }
        if (postMapper.selectById(coveredPostId) == null) {
            throw BizException.param("被替岗位不存在或已删除，不能安排替岗");
        }
        int weekday = weekdayOf(year, month, req.getDay());
        Long demandCount = demandMapper.selectCount(new LambdaQueryWrapper<SchDemand>()
                .eq(SchDemand::getPostId, coveredPostId)
                .eq(SchDemand::getShiftId, shiftId)
                .eq(SchDemand::getWeekday, weekday));
        if (demandCount == null || demandCount == 0) {
            throw BizException.param("该岗位当天没有「" + shift.getName() + "」的需求，目标格不存在，不能安排替岗");
        }

        if (subCell != null && !shiftId.equals(subCell.getShiftId())) {
            throw BizException.conflict(sub.getName() + " 当天已排了「" + shiftService.getEntity(subCell.getShiftId()).getName()
                    + "」，一天只能上一个班；请先把他的班调整掉");
        }
        if (subCell != null && subCell.getIsSubstitute() != null && subCell.getIsSubstitute() == 1) {
            Long prev = subCell.getSubstituteFor();
            SchStaff prevStaff = prev == null ? null : staffMapper.selectById(prev);
            throw BizException.conflict(sub.getName() + " 当天已在替岗"
                    + (prevStaff == null ? "" : "（替 " + prevStaff.getName() + "）")
                    + "，不能重复替岗；如需调整请先置休");
        }

        String summary = "替岗前快照：" + sub.getName() + " 替 " + target.getName() + " "
                + month + "-" + req.getDay() + " " + shift.getName()
                + "（操作人：" + versionService.currentUserName() + "）";
        SchVersion version = versionService.snapshot(year, month, SchConstants.ACTION_SAVE, summary);

        if (targetCell != null) {
            scheduleMapper.deleteCell(year, month, req.getDay(), target.getId());
        }
        Long cellId;
        if (subCell == null) {
            SchSchedule row = new SchSchedule();
            row.setYear(year);
            row.setMonth(month);
            row.setDay(req.getDay());
            row.setStaffId(sub.getId());
            row.setPostId(coveredPostId);
            row.setShiftId(shiftId);
            row.setStatus(SchConstants.STATUS_WORK);
            row.setSource(SchConstants.SOURCE_MANUAL);
            row.setSubstituteFor(target.getId());
            row.setIsSubstitute(1);
            scheduleMapper.insert(row);
            cellId = row.getId();
        } else {
            subCell.setPostId(coveredPostId);
            subCell.setSource(SchConstants.SOURCE_MANUAL);
            subCell.setSubstituteFor(target.getId());
            subCell.setIsSubstitute(1);
            RowGuard.updated(scheduleMapper.updateById(subCell), "该排班格已被他人修改，请刷新后重试");
            cellId = subCell.getId();
        }

        AuditContext.setTargetId(cellId);
        Map<String, Object> ret = new LinkedHashMap<>();
        String message = sub.getName() + " 替 " + target.getName() + " 上 " + month + "-" + req.getDay() + " " + shift.getName();
        ret.put("message", message);
        ret.put("postId", coveredPostId);
        ret.put("crossPost", !Objects.equals(target.getPostId(), sub.getPostId()));
        ret.put("versionId", version.getId());
        ret.put("versionNo", version.getVersionNo());
        ret.put("cellId", cellId);

        int continuous = continuousDays(year, month, req.getDay(), sub.getId());
        if (continuous >= 7) {
            ret.put("warning", sub.getName() + " 已连续上班 " + continuous + " 天，请确认是否需要补休");
        }
        // 回带当天该岗位的缺口，方便前端直接提示「还缺几个人」
        ret.put("gap", dayGap(year, month, req.getDay(), coveredPostId));
        return ret;
    }

    /** 某天某岗位还缺几个人（所有班次合计） */
    private int dayGap(int year, int month, int day, Long postId) {
        if (postId == null) {
            return 0;
        }
        int wd = weekdayOf(year, month, day);
        Map<String, Integer> demand = new HashMap<>();
        for (SchDemand d : demandMapper.selectList(null)) {
            if (postId.equals(d.getPostId())) {
                demand.put(d.getShiftId() + ":" + d.getWeekday(), d.getRequiredCount() == null ? 0 : d.getRequiredCount());
            }
        }
        Set<Long> activeStaffIds = staffMapper.selectList(new LambdaQueryWrapper<SchStaff>()
                .eq(SchStaff::getActive, 1)).stream().map(SchStaff::getId).collect(Collectors.toSet());
        Map<Long, Integer> got = new HashMap<>();
        for (SchSchedule c : scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .eq(SchSchedule::getDay, day).eq(SchSchedule::getPostId, postId))) {
            if (activeStaffIds.contains(c.getStaffId())) {
                got.merge(c.getShiftId(), 1, Integer::sum);
            }
        }
        int gap = 0;
        for (Map.Entry<String, Integer> e : demand.entrySet()) {
            String[] parts = e.getKey().split(":");
            if (Integer.parseInt(parts[1]) != wd) {
                continue;
            }
            int need = e.getValue();
            int has = got.getOrDefault(Long.parseLong(parts[0]), 0);
            if (has < need) {
                gap += need - has;
            }
        }
        return gap;
    }

    private int continuousDays(int year, int month, int day, Long staffId) {
        List<SchSchedule> rows = scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .eq(SchSchedule::getStaffId, staffId));
        Set<Integer> days = rows.stream().map(SchSchedule::getDay).collect(Collectors.toSet());
        int count = 0;
        int d = day;
        while (days.contains(d)) {
            count++;
            d--;
            if (d < 1) {
                break;
            }
        }
        return count;
    }

    // ---------------------------------------------------------------- 清空

    /** 清空当月排班：先拍下删除前的完整排班快照（CLEAR），再整月删除，历史仍可回滚回来。 */
    @Transactional
    public Map<String, Object> resetMonth(Integer yearParam, Integer monthParam) {
        int year = SchConstants.requireYear(yearParam);
        int month = SchConstants.requireMonth(monthParam);
        Long count = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month));
        if (count == null || count == 0) {
            throw BizException.param(year + " 年 " + month + " 月还没有排班，不需要清空");
        }
        String summary = "清空 " + year + " 年 " + month + " 月排班（删除 " + count + " 个班次），操作人："
                + versionService.currentUserName();
        // 先快照（含全部格子）再删，失败同事务回滚
        SchVersion version = versionService.snapshot(year, month, SchConstants.ACTION_CLEAR, summary);
        scheduleMapper.deleteByMonth(year, month);
        AuditContext.setTargetId(version.getId());
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("deleted", count);
        ret.put("versionId", version.getId());
        ret.put("versionNo", version.getVersionNo());
        ret.put("message", summary);
        return ret;
    }

    // ---------------------------------------------------------------- 导出 / 归档

    public void export(Integer yearParam, Integer monthParam, HttpServletResponse response) {
        int year = SchConstants.requireYear(yearParam);
        int month = SchConstants.requireMonth(monthParam);
        AuditContext.setTargetId((long) year * 100 + month);
        MatrixVo matrix = matrix(year, month);
        List<ScheduleExportRow> rows = buildRows(matrix);
        String fileName = year + "年" + month + "月排班表";
        ExcelHelper.write(response, fileName, "排班表", ScheduleExportRow.class, rows);
        try {
            archive(year, month, rows, "export");
        } catch (Exception e) {
            log.warn("排班表导出归档失败 {}-{}：{}", year, month, e.getMessage());
        }
    }

    public void archiveMonth(Integer yearParam, Integer monthParam, String trigger) {
        int year = SchConstants.requireYear(yearParam);
        int month = SchConstants.requireMonth(monthParam);
        AuditContext.setTargetId((long) year * 100 + month);
        archive(year, month, buildRows(matrix(year, month)), trigger);
    }

    private void archive(int year, int month, List<ScheduleExportRow> rows, String trigger) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        EasyExcel.write(bos, ScheduleExportRow.class).sheet("排班表").doWrite(rows);
        archiveService.archive(new ArchiveCommand()
                .setModuleCode(ModuleCode.SCHEDULE.getCode())
                .setObjectType("sch_schedule")
                .setObjectId((long) year * 100 + month)
                .setVersionNo(1)
                .setFileName(year + "年" + month + "月排班表")
                .setExt("xlsx")
                .setContent(bos.toByteArray())
                .setTriggerType(trigger));
    }

    public List<ScheduleExportRow> buildRows(MatrixVo matrix) {
        List<ScheduleExportRow> rows = new ArrayList<>();
        int no = 0;
        for (MatrixVo.RowVo row : matrix.getRows()) {
            ScheduleExportRow r = new ScheduleExportRow();
            r.setNo(++no);
            r.setPostName(row.getPostName());
            r.setStaffName(row.getStaffName());
            r.setWorkDays(row.getWorkDays());
            List<String> values = new ArrayList<>();
            for (int d = 1; d <= 31; d++) {
                MatrixVo.CellVo cell = row.getCells().get(d);
                values.add(cell == null ? "" : cell.getShortName());
            }
            r.setD1(get(values, 0));
            r.setD2(get(values, 1));
            r.setD3(get(values, 2));
            r.setD4(get(values, 3));
            r.setD5(get(values, 4));
            r.setD6(get(values, 5));
            r.setD7(get(values, 6));
            r.setD8(get(values, 7));
            r.setD9(get(values, 8));
            r.setD10(get(values, 9));
            r.setD11(get(values, 10));
            r.setD12(get(values, 11));
            r.setD13(get(values, 12));
            r.setD14(get(values, 13));
            r.setD15(get(values, 14));
            r.setD16(get(values, 15));
            r.setD17(get(values, 16));
            r.setD18(get(values, 17));
            r.setD19(get(values, 18));
            r.setD20(get(values, 19));
            r.setD21(get(values, 20));
            r.setD22(get(values, 21));
            r.setD23(get(values, 22));
            r.setD24(get(values, 23));
            r.setD25(get(values, 24));
            r.setD26(get(values, 25));
            r.setD27(get(values, 26));
            r.setD28(get(values, 27));
            r.setD29(get(values, 28));
            r.setD30(get(values, 29));
            r.setD31(get(values, 30));
            rows.add(r);
        }
        return rows;
    }

    private String get(List<String> list, int index) {
        return index < list.size() ? list.get(index) : "";
    }
}
