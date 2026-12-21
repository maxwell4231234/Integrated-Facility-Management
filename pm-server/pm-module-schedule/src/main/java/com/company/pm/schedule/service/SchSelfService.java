package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.LeaveSaveRequest;
import com.company.pm.schedule.dto.request.SwapCreateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.engine.EffectiveRule;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchLeaveRequest;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPlan;
import com.company.pm.schedule.entity.SchSwapRequest;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 员工自助：只以当前登录账号关联的排班人员为主体，不接收他人的 personId 参数，
 * 在接口层保证普通员工看不到/改不了他人数据。
 */
@Service
public class SchSelfService {

    private static final String NOT_LINKED = "当前账号未关联排班人员档案，请联系排班管理员在「排班人员」中绑定本登录账号";

    private final SchPersonMapper personMapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchPersonService personService;
    private final SchPlanService planService;
    private final SchLeaveService leaveService;
    private final SchSwapService swapService;
    private final SchNoticeService noticeService;
    private final ScheduleContextService contextService;

    public SchSelfService(SchPersonMapper personMapper, SchAssignmentMapper assignmentMapper,
                          SchPersonService personService, SchPlanService planService,
                          SchLeaveService leaveService, SchSwapService swapService,
                          SchNoticeService noticeService, ScheduleContextService contextService) {
        this.personMapper = personMapper;
        this.assignmentMapper = assignmentMapper;
        this.personService = personService;
        this.planService = planService;
        this.leaveService = leaveService;
        this.swapService = swapService;
        this.noticeService = noticeService;
        this.contextService = contextService;
    }

    private Long requireUserId() {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.forbidden("请先登录");
        }
        return userId;
    }

    private SchPerson findLinked() {
        Long userId = requireUserId();
        return personMapper.selectOne(new LambdaQueryWrapper<SchPerson>()
                .eq(SchPerson::getUserId, userId)
                .orderByAsc(SchPerson::getId)
                .last("LIMIT 1"));
    }

    private SchPerson requireLinked() {
        SchPerson p = findLinked();
        if (p == null) {
            throw BizException.param(NOT_LINKED);
        }
        return p;
    }

    public SchVos.SelfProfileVo profile() {
        LoginUser lu = UserContext.get();
        Long userId = requireUserId();
        SchVos.SelfProfileVo vo = new SchVos.SelfProfileVo();
        vo.setUserRealName(lu == null ? null : lu.getRealName());
        vo.setUsername(lu == null ? null : lu.getUsername());
        vo.setUnreadNotices(noticeService.unreadCount(userId));
        SchPerson p = findLinked();
        if (p == null) {
            vo.setLinked(false);
            vo.setHint(NOT_LINKED);
            return vo;
        }
        vo.setLinked(true);
        vo.setHint(null);
        SchVos.PersonVo personVo = personService.getVo(p.getId());
        vo.setPerson(personVo);
        SchRuleResolver.Resolved resolved = contextService.resolveFor(p.getId(), p.getPrimaryPositionId());
        if (resolved != null && resolved.rule != null) {
            vo.setEffectiveRule(toRuleVo(p, resolved.rule));
        }
        return vo;
    }

    private SchVos.RuleVo toRuleVo(SchPerson p, EffectiveRule r) {
        SchVos.RuleVo vo = new SchVos.RuleVo();
        vo.setScope("EFFECTIVE");
        vo.setScopeLabel("生效规则");
        vo.setScopeId(p.getId());
        vo.setScopeName(p.getName());
        vo.setMaxShiftsPerDay(r.getMaxShiftsPerDay());
        vo.setMaxWeeklyHours(r.getMaxWeeklyHours());
        vo.setMaxWeeklyDays(r.getMaxWeeklyDays());
        vo.setMaxContinuousDays(r.getMaxContinuousDays());
        vo.setMinRestHours(r.getMinRestHours());
        vo.setNightRest(r.getNightRest());
        vo.setMaxNightStreak(r.getMaxNightStreak());
        vo.setHolidayWorkAllowed(r.getHolidayWorkAllowed());
        vo.setFixedRestWeekdays(r.getFixedRestWeekdays());
        List<Integer> wd = SchConstants.parseWeekdays(r.getFixedRestWeekdays());
        StringBuilder sb = new StringBuilder();
        for (Integer w : wd) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(SchConstants.weekdayCn(w));
        }
        vo.setFixedRestWeekdaysLabel(wd.isEmpty() ? "无" : sb.toString());
        vo.setAllowSwap(r.getAllowSwap());
        vo.setAllowConsecutive(r.getAllowConsecutive());
        List<String> hardList = new ArrayList<>();
        for (String code : SchConstants.RULE_ITEMS.keySet()) {
            if (r.getHardCodes() != null && r.getHardCodes().contains(code)) {
                hardList.add(code);
            }
        }
        vo.setHardCodeList(hardList);
        vo.setHardCodes(String.join(",", hardList));
        vo.setRemark("按 人员 > 岗位 > 班组 > 全局 逐项解析的生效规则");
        return vo;
    }

    public SchVos.BoardVo myBoard(Integer year, Integer month) {
        SchPerson p = requireLinked();
        int y = SchConstants.requireYear(year);
        int m = SchConstants.requireMonth(month);
        SchPlan published = planService.latestPlan(y, m, "PUBLISHED");
        SchVos.BoardVo board;
        if (published == null) {
            board = planService.board(null, y, m, null, null, p.getId(), null);
            board.getStats().put("hint", "该月暂无已发布排班");
        } else {
            board = planService.board(published.getId(), y, m, null, null, p.getId(), "PUBLISHED");
        }
        return board;
    }

    public List<SchVos.LeaveVo> myLeaves() {
        SchPerson p = requireLinked();
        return leaveService.list(p.getId(), null, null, null);
    }

    @Transactional
    public Long applyLeave(LeaveSaveRequest req) {
        SchPerson p = requireLinked();
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        req.setPersonId(p.getId());
        return leaveService.create(req);
    }

    @Transactional
    public void cancelLeave(Long id) {
        SchPerson p = requireLinked();
        SchLeaveRequest lv = leaveService.requireLeave(id);
        leaveService.checkOwner(lv, p.getId());
        leaveService.cancel(id);
    }

    public List<SchVos.SwapVo> mySwaps() {
        SchPerson p = requireLinked();
        return swapService.list(p.getId(), null, null);
    }

    public SchVos.SwapVo previewSwap(SwapCreateRequest req) {
        SchPerson p = requireLinked();
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        req.setRequesterPersonId(p.getId());
        return swapService.preview(req);
    }

    @Transactional
    public Long createSwap(SwapCreateRequest req) {
        SchPerson p = requireLinked();
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        req.setRequesterPersonId(p.getId());
        return swapService.create(req);
    }

    @Transactional
    public void cancelSwap(Long id) {
        SchPerson p = requireLinked();
        SchSwapRequest sw = swapService.requireSwap(id);
        swapService.checkOwner(sw, p.getId());
        swapService.cancel(id);
    }

    public List<SchVos.NoticeVo> myNotices() {
        return noticeService.mine(requireUserId());
    }

    @Transactional
    public void readNotice(Long id) {
        noticeService.markMineRead(requireUserId(), id);
    }

    @Transactional
    public int readAllNotices() {
        return noticeService.markAllMineRead(requireUserId());
    }

    @Transactional
    public int confirm(Map<String, Object> body) {
        SchPerson p = requireLinked();
        if (body == null || body.get("planId") == null) {
            throw BizException.param("请指定要确认的排班版本");
        }
        Long planId;
        try {
            planId = Long.parseLong(String.valueOf(body.get("planId")).trim());
        } catch (NumberFormatException e) {
            throw BizException.param("排班版本参数不合法");
        }
        LocalDate date = null;
        if (body.get("date") != null && StringUtils.hasText(String.valueOf(body.get("date")))) {
            try {
                date = LocalDate.parse(String.valueOf(body.get("date")).trim());
            } catch (DateTimeParseException e) {
                throw BizException.param("日期格式应为 yyyy-MM-dd");
            }
        }
        SchPlan plan = planService.requirePlan(planId);
        if (!"PUBLISHED".equals(plan.getStatus())) {
            throw BizException.conflict("只有已发布的排班可以确认，当前状态："
                    + SchConstants.label(SchConstants.PLAN_STATUS, plan.getStatus()));
        }
        List<SchAssignment> list = assignmentMapper.selectList(new LambdaQueryWrapper<SchAssignment>()
                .eq(SchAssignment::getPlanId, planId)
                .eq(SchAssignment::getPersonId, p.getId())
                .eq(date != null, SchAssignment::getWorkDate, date));
        int count = 0;
        for (SchAssignment a : list) {
            if (a.getConfirmed() != null && a.getConfirmed() == 1) {
                continue;
            }
            a.setConfirmed(1);
            a.setConfirmedAt(LocalDateTime.now());
            RowGuard.updated(assignmentMapper.updateById(a), "排班记录已被他人修改，请刷新后重试");
            count++;
        }
        return count;
    }

    /** 当前登录账号绑定的排班人员 id（未绑定时返回 null） */
    public Long currentPersonId() {
        SchPerson p = findLinked();
        return p == null ? null : p.getId();
    }

    /** 校验目标人员属于当前登录账号 */
    public boolean isSelf(Long personId) {
        return Objects.equals(personId, currentPersonId());
    }
}
