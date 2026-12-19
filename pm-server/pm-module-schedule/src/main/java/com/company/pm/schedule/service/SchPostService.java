package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.DemandItem;
import com.company.pm.schedule.dto.request.PostSaveRequest;
import com.company.pm.schedule.dto.vo.PostVo;
import com.company.pm.schedule.dto.vo.ShiftVo;
import com.company.pm.schedule.entity.SchDemand;
import com.company.pm.schedule.entity.SchPost;
import com.company.pm.schedule.entity.SchSchedule;
import com.company.pm.schedule.entity.SchShift;
import com.company.pm.schedule.entity.SchStaff;
import com.company.pm.schedule.mapper.SchDemandMapper;
import com.company.pm.schedule.mapper.SchPostMapper;
import com.company.pm.schedule.mapper.SchScheduleMapper;
import com.company.pm.schedule.mapper.SchShiftMapper;
import com.company.pm.schedule.mapper.SchStaffMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 排班岗位：编制、休息规则、以及「班次 × 星期」的需求人数。
 *
 * 需求是排班的唯一人数口径；岗位只决定「谁在这个池子里」「按什么节奏休息」。
 */
@Service
public class SchPostService {

    private final SchPostMapper postMapper;
    private final SchStaffMapper staffMapper;
    private final SchShiftMapper shiftMapper;
    private final SchDemandMapper demandMapper;
    private final SchScheduleMapper scheduleMapper;

    public SchPostService(SchPostMapper postMapper, SchStaffMapper staffMapper,
                          SchShiftMapper shiftMapper, SchDemandMapper demandMapper,
                          SchScheduleMapper scheduleMapper) {
        this.postMapper = postMapper;
        this.staffMapper = staffMapper;
        this.shiftMapper = shiftMapper;
        this.demandMapper = demandMapper;
        this.scheduleMapper = scheduleMapper;
    }

    // ---------------------------------------------------------------- 查询

    public List<PostVo> list(Boolean schedulableOnly) {
        LocalDate now = LocalDate.now();
        return list(schedulableOnly, now.getYear(), now.getMonthValue());
    }

    public List<PostVo> list(Boolean schedulableOnly, int year, int month) {
        LambdaQueryWrapper<SchPost> w = new LambdaQueryWrapper<SchPost>()
                .eq(Boolean.TRUE.equals(schedulableOnly), SchPost::getSchedulable, 1)
                .orderByAsc(SchPost::getSortNo).orderByAsc(SchPost::getId);
        List<SchPost> posts = postMapper.selectList(w);
        Map<Long, Integer> counts = staffCounts();
        Map<Long, Map<Long, Map<Integer, Integer>>> demands = demandTree();
        List<SchShift> shifts = shiftMapper.selectList(new LambdaQueryWrapper<SchShift>()
                .orderByAsc(SchShift::getSortNo).orderByAsc(SchShift::getId));

        List<PostVo> vos = new ArrayList<>();
        for (SchPost p : posts) {
            vos.add(toVo(p, counts.getOrDefault(p.getId(), 0),
                    demands.getOrDefault(p.getId(), Map.of()), shifts, year, month));
        }
        return vos;
    }

    /** 所有需求行，用于生成排班时建立索引 */
    public List<SchDemand> allDemands() {
        return demandMapper.selectList(null);
    }

    private Map<Long, Map<Long, Map<Integer, Integer>>> demandTree() {
        Map<Long, Map<Long, Map<Integer, Integer>>> tree = new HashMap<>();
        for (SchDemand d : allDemands()) {
            tree.computeIfAbsent(d.getPostId(), k -> new HashMap<>())
                    .computeIfAbsent(d.getShiftId(), k -> new HashMap<>())
                    .put(d.getWeekday(), d.getRequiredCount() == null ? 0 : d.getRequiredCount());
        }
        return tree;
    }

    private Map<Long, Integer> staffCounts() {
        Map<Long, Integer> map = new HashMap<>();
        for (SchStaff s : staffMapper.selectList(new LambdaQueryWrapper<SchStaff>().eq(SchStaff::getActive, 1))) {
            if (s.getPostId() != null) {
                map.merge(s.getPostId(), 1, Integer::sum);
            }
        }
        return map;
    }

    public PostVo toVo(SchPost p) {
        LocalDate now = LocalDate.now();
        return toVo(p, staffCounts().getOrDefault(p.getId(), 0),
                demandTree().getOrDefault(p.getId(), Map.of()),
                shiftMapper.selectList(new LambdaQueryWrapper<SchShift>()
                        .orderByAsc(SchShift::getSortNo).orderByAsc(SchShift::getId)),
                now.getYear(), now.getMonthValue());
    }

    public PostVo toVo(SchPost p, int staffCount, Map<Long, Map<Integer, Integer>> demands,
                       List<SchShift> shifts, int year, int month) {
        int dayCount = SchConstants.daysInMonth(year, month);
        PostVo vo = new PostVo();
        vo.setId(p.getId());
        vo.setName(p.getName());
        vo.setRequiredCount(p.getRequiredCount());
        vo.setSchedulable(p.getSchedulable());
        vo.setSchedulableLabel(p.getSchedulable() != null && p.getSchedulable() == 1 ? "参与排班" : "不参与");
        vo.setSortNo(p.getSortNo());
        vo.setActive(p.getActive());
        vo.setRemark(p.getRemark());
        vo.setStaffCount(staffCount);

        vo.setRuleType(p.getRuleType() == null ? SchConstants.RULE_MONTH_REST : p.getRuleType());
        vo.setRuleTypeLabel(SchConstants.RULE_LABELS.getOrDefault(vo.getRuleType(), vo.getRuleType()));
        vo.setCycleWork(p.getCycleWork());
        vo.setCycleRest(p.getCycleRest());
        vo.setMonthRest(p.getMonthRest());
        vo.setRestWeekdays(p.getRestWeekdays());
        vo.setRuleLabel(SchConstants.ruleLabel(p.getRuleType(), p.getCycleWork(), p.getCycleRest(),
                p.getMonthRest(), p.getRestWeekdays()));
        int restQuota = SchConstants.restQuotaDays(p.getRuleType(), p.getCycleWork(), p.getCycleRest(),
                p.getMonthRest(), p.getRestWeekdays(), year, month);
        vo.setMonthRestDays(restQuota);

        // 需求：全部班次都回显一行（含停用班次的历史需求），但汇总人天只算启用班次
        int[] perWeekdayNeed = new int[8];
        for (SchShift s : shifts) {
            Map<Integer, Integer> counts = demands.getOrDefault(s.getId(), Map.of());
            boolean activeShift = s.getActive() == null || s.getActive() == 1;
            PostVo.DemandRowVo row = new PostVo.DemandRowVo();
            row.setShiftId(s.getId());
            row.setShiftName(s.getName());
            row.setShortName(s.getShortName());
            row.setColor(s.getColor());
            row.setTimeLabel(ShiftVo.label(s.getStartTime(), s.getEndTime(), s.getCrossDay()));
            row.setActive(s.getActive() == null ? 1 : s.getActive());
            int total = 0;
            for (int wd = 1; wd <= 7; wd++) {
                int c = counts.getOrDefault(wd, 0);
                row.getCounts().add(c);
                if (activeShift) {
                    perWeekdayNeed[wd] += c;
                }
                total += c;
            }
            row.setTotal(total);
            vo.getDemands().add(row);
        }

        List<Integer> byWeekday = new ArrayList<>();
        Map<Integer, Integer> demandMap = new LinkedHashMap<>();
        for (int wd = 1; wd <= 7; wd++) {
            byWeekday.add(perWeekdayNeed[wd]);
            demandMap.put(wd, perWeekdayNeed[wd]);
        }
        vo.setDemandByWeekday(byWeekday);
        vo.setDemandMap(demandMap);

        int needPersonDays = 0;
        for (int d = 1; d <= dayCount; d++) {
            int wd = LocalDate.of(year, month, d).getDayOfWeek().getValue();
            needPersonDays += perWeekdayNeed[wd];
        }
        vo.setMonthNeedPersonDays(needPersonDays);
        int capacity = Math.max(0, staffCount * (dayCount - restQuota));
        vo.setMonthCapacityPersonDays(capacity);
        vo.setBalancePersonDays(capacity - needPersonDays);
        return vo;
    }

    public SchPost getEntity(Long id) {
        SchPost p = postMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("岗位不存在或已删除");
        }
        return p;
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(PostSaveRequest req) {
        checkName(req.getName().trim(), null);
        SchPost p = new SchPost();
        apply(p, req);
        postMapper.insert(p);
        saveDemands(p.getId(), req.getDemands());
        AuditContext.setTargetId(p.getId());
        return p.getId();
    }

    @Transactional
    public void update(Long id, PostSaveRequest req) {
        SchPost p = getEntity(id);
        checkName(req.getName().trim(), id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(p), 2500));
        AuditContext.setTargetId(id);
        apply(p, req);
        RowGuard.updated(postMapper.updateById(p), "岗位已被他人修改，请刷新后重试");
        if (req.getDemands() != null) {
            saveDemands(id, req.getDemands());
        }
        AuditContext.setAfter(JsonUtils.toJsonQuietly(toVo(p), 2500));
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long used = staffMapper.selectCount(new LambdaQueryWrapper<SchStaff>().eq(SchStaff::getPostId, id));
        LocalDate now = LocalDate.now();
        int curYear = now.getYear();
        int curMonth = now.getMonthValue();
        Long scheduled = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getPostId, id)
                .and(w -> w.gt(SchSchedule::getYear, curYear)
                        .or(x -> x.eq(SchSchedule::getYear, curYear).ge(SchSchedule::getMonth, curMonth))));
        boolean hasStaff = used != null && used > 0;
        boolean hasSchedule = scheduled != null && scheduled > 0;
        if (hasStaff || hasSchedule) {
            StringBuilder msg = new StringBuilder();
            if (hasStaff) {
                msg.append("该岗位下还有 ").append(used).append(" 名人员，请先调整人员岗位或停用该岗位");
            }
            if (hasSchedule) {
                if (msg.length() > 0) {
                    msg.append("；");
                }
                msg.append("该岗位当月及以后还有 ").append(scheduled).append(" 条排班记录，请先清空或调整排班");
            }
            throw BizException.conflict(msg.toString());
        }
        AuditContext.setTargetId(id);
        demandMapper.deleteByPost(id);
        postMapper.deletePhysical(id);
    }

    /** 整岗覆盖保存需求：先物理删旧行（逻辑删除会撞唯一键），再插非零的格子 */
    private void saveDemands(Long postId, List<DemandItem> items) {
        if (items == null) {
            return;
        }
        demandMapper.deleteByPost(postId);
        if (items.isEmpty()) {
            return;
        }
        Map<Long, SchShift> shifts = shiftMapper.selectList(null).stream()
                .collect(Collectors.toMap(SchShift::getId, s -> s, (a, b) -> a));
        int saved = 0;
        for (DemandItem item : items) {
            if (item.getShiftId() == null || item.getWeekday() == null) {
                continue;
            }
            if (!shifts.containsKey(item.getShiftId())) {
                throw BizException.param("班次不存在，请先刷新页面再保存");
            }
            int count = item.getRequiredCount() == null ? 0 : item.getRequiredCount();
            if (count <= 0) {
                continue;
            }
            SchDemand d = new SchDemand();
            d.setPostId(postId);
            d.setShiftId(item.getShiftId());
            d.setWeekday(item.getWeekday());
            d.setRequiredCount(count);
            demandMapper.insert(d);
            saved++;
        }
    }

    private void apply(SchPost p, PostSaveRequest req) {
        p.setName(req.getName().trim());
        p.setRequiredCount(req.getRequiredCount() == null || req.getRequiredCount() < 1 ? 1 : req.getRequiredCount());
        p.setSchedulable(req.getSchedulable() == null ? 1 : req.getSchedulable());
        p.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        p.setActive(req.getActive() == null ? 1 : req.getActive());
        p.setRemark(req.getRemark());

        String ruleType = StringUtils.hasText(req.getRuleType()) ? req.getRuleType() : SchConstants.RULE_MONTH_REST;
        if (!SchConstants.RULE_LABELS.containsKey(ruleType)) {
            throw BizException.param("未知的休息规则：" + ruleType);
        }
        p.setRuleType(ruleType);
        if (SchConstants.RULE_CYCLE.equals(ruleType)) {
            int work = req.getCycleWork() == null ? 5 : req.getCycleWork();
            int rest = req.getCycleRest() == null ? 2 : req.getCycleRest();
            if (work < 1 || work > 31) {
                throw BizException.param("「上X休Y」的工作天数应在 1-31 天之间");
            }
            if (rest < 1 || rest > 31) {
                throw BizException.param("「上X休Y」的休息天数应在 1-31 天之间（至少休 1 天）");
            }
            p.setCycleWork(work);
            p.setCycleRest(rest);
        } else {
            p.setCycleWork(req.getCycleWork() == null ? 5 : Math.max(1, req.getCycleWork()));
            p.setCycleRest(req.getCycleRest() == null ? 2 : Math.max(0, req.getCycleRest()));
        }
        p.setMonthRest(req.getMonthRest() == null ? 4 : Math.min(31, Math.max(0, req.getMonthRest())));
        String restWeekdays = StringUtils.hasText(req.getRestWeekdays()) ? req.getRestWeekdays() : "6,7";
        List<Integer> parsed = SchConstants.parseWeekdays(restWeekdays);
        if (SchConstants.RULE_WEEKEND.equals(ruleType) && parsed.isEmpty()) {
            throw BizException.param("固定星期休至少要选一天休息日");
        }
        p.setRestWeekdays(parsed.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    private void checkName(String name, Long excludeId) {
        if (!StringUtils.hasText(name)) {
            throw BizException.param("岗位名称不能为空");
        }
        SchPost exist = postMapper.selectOne(new LambdaQueryWrapper<SchPost>()
                .eq(SchPost::getName, name).last("LIMIT 1"));
        if (exist != null && !exist.getId().equals(excludeId)) {
            throw BizException.conflict("岗位「" + name + "」已存在");
        }
    }
}
