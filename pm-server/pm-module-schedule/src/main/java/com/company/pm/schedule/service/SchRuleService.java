package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchRestRule;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchRestRuleMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 工作休息规则配置（全局/班组/岗位/人员四级）。 */
@Service
public class SchRuleService {

    private final SchRestRuleMapper mapper;
    private final SchTeamMapper teamMapper;
    private final SchPositionMapper positionMapper;
    private final SchPersonMapper personMapper;

    public SchRuleService(SchRestRuleMapper mapper, SchTeamMapper teamMapper, SchPositionMapper positionMapper,
                          SchPersonMapper personMapper) {
        this.mapper = mapper;
        this.teamMapper = teamMapper;
        this.positionMapper = positionMapper;
        this.personMapper = personMapper;
    }

    public List<SchVos.RuleVo> list(String scope) {
        List<SchRestRule> rules = mapper.selectList(new LambdaQueryWrapper<SchRestRule>()
                .eq(StringUtils.hasText(scope), SchRestRule::getScope, scope)
                .orderByAsc(SchRestRule::getId));
        Map<Long, String> teamNames = new HashMap<>();
        for (SchTeam t : teamMapper.selectList(null)) {
            teamNames.put(t.getId(), t.getName());
        }
        Map<Long, String> posNames = new HashMap<>();
        for (SchPosition p : positionMapper.selectList(null)) {
            posNames.put(p.getId(), p.getName());
        }
        Map<Long, String> personNames = new HashMap<>();
        for (SchPerson p : personMapper.selectList(null)) {
            personNames.put(p.getId(), p.getName());
        }
        List<SchVos.RuleVo> out = new ArrayList<>();
        for (SchRestRule r : rules) {
            out.add(toVo(r, teamNames, posNames, personNames));
        }
        return out;
    }

    public SchVos.RuleVo toVo(SchRestRule r, Map<Long, String> teamNames,
                              Map<Long, String> posNames, Map<Long, String> personNames) {
        SchVos.RuleVo vo = new SchVos.RuleVo();
        vo.setId(r.getId());
        vo.setScope(r.getScope());
        vo.setScopeLabel(SchConstants.label(SchConstants.RULE_SCOPES, r.getScope()));
        vo.setScopeId(r.getScopeId());
        String name = "全局";
        if ("TEAM".equals(r.getScope())) {
            name = teamNames.getOrDefault(r.getScopeId(), "班组#" + r.getScopeId());
        } else if ("POSITION".equals(r.getScope())) {
            name = posNames.getOrDefault(r.getScopeId(), "岗位#" + r.getScopeId());
        } else if ("PERSON".equals(r.getScope())) {
            name = personNames.getOrDefault(r.getScopeId(), "人员#" + r.getScopeId());
        }
        vo.setScopeName(name);
        vo.setMaxShiftsPerDay(r.getMaxShiftsPerDay());
        vo.setMaxWeeklyHours(r.getMaxWeeklyHours());
        vo.setMaxWeeklyDays(r.getMaxWeeklyDays());
        vo.setMaxContinuousDays(r.getMaxContinuousDays());
        vo.setMinRestHours(r.getMinRestHours());
        vo.setNightRest(r.getNightRest());
        vo.setMaxNightStreak(r.getMaxNightStreak());
        vo.setHolidayWorkAllowed(r.getHolidayWorkAllowed());
        vo.setFixedRestWeekdays(r.getFixedRestWeekdays());
        vo.setFixedRestWeekdaysLabel(weekdayLabel(r.getFixedRestWeekdays()));
        vo.setAllowSwap(r.getAllowSwap());
        vo.setAllowConsecutive(r.getAllowConsecutive());
        vo.setHardCodes(r.getHardCodes());
        vo.setHardCodeList(parseCodes(r.getHardCodes()));
        vo.setRemark(r.getRemark());
        return vo;
    }

    private String weekdayLabel(String text) {
        List<Integer> list = SchConstants.parseWeekdays(text);
        if (list.isEmpty()) {
            return "无";
        }
        StringBuilder sb = new StringBuilder();
        for (Integer w : list) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(SchConstants.weekdayCn(w));
        }
        return sb.toString();
    }

    private List<String> parseCodes(String text) {
        List<String> list = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return list;
        }
        for (String part : text.split("[,，\\s]+")) {
            if (!part.isBlank()) {
                list.add(part.trim());
            }
        }
        return list;
    }

    public SchRestRule getEntity(Long id) {
        SchRestRule r = mapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("规则不存在或已删除");
        }
        return r;
    }

    @Transactional
    public Long create(SchRestRule req) {
        normalizeAndValidate(req, null);
        SchRestRule r = new SchRestRule();
        apply(r, req);
        mapper.insert(r);
        return r.getId();
    }

    @Transactional
    public void update(Long id, SchRestRule req) {
        SchRestRule r = getEntity(id);
        normalizeAndValidate(req, id);
        // scope 与 scopeId 代表规则归属对象，编辑时不允许改归属（要改请删掉重建）
        r.setMaxShiftsPerDay(req.getMaxShiftsPerDay());
        r.setMaxWeeklyHours(req.getMaxWeeklyHours());
        r.setMaxWeeklyDays(req.getMaxWeeklyDays());
        r.setMaxContinuousDays(req.getMaxContinuousDays());
        r.setMinRestHours(req.getMinRestHours());
        r.setNightRest(req.getNightRest());
        r.setMaxNightStreak(req.getMaxNightStreak());
        r.setHolidayWorkAllowed(req.getHolidayWorkAllowed());
        r.setFixedRestWeekdays(req.getFixedRestWeekdays());
        r.setAllowSwap(req.getAllowSwap());
        r.setAllowConsecutive(req.getAllowConsecutive());
        r.setHardCodes(req.getHardCodes());
        r.setRemark(req.getRemark());
        RowGuard.updated(mapper.updateById(r), "规则已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        RowGuard.deleted(mapper.deletePhysical(id), "规则不存在或已删除");
    }

    private void normalizeAndValidate(SchRestRule req, Long excludeId) {
        if (req == null) {
            throw BizException.param("规则参数不能为空");
        }
        String scope = req.getScope();
        if (!StringUtils.hasText(scope) || !SchConstants.RULE_SCOPES.containsKey(scope)) {
            throw BizException.param("规则作用域不合法（GLOBAL/TEAM/POSITION/PERSON）");
        }
        long scopeId = req.getScopeId() == null ? 0L : req.getScopeId();
        if ("GLOBAL".equals(scope)) {
            if (scopeId != 0L) {
                throw BizException.param("全局规则的归属对象必须为空");
            }
        } else {
            if (scopeId <= 0) {
                throw BizException.param("请选择规则归属的" + SchConstants.label(SchConstants.RULE_SCOPES, scope));
            }
            boolean exists = switch (scope) {
                case "TEAM" -> teamMapper.selectById(scopeId) != null;
                case "POSITION" -> positionMapper.selectById(scopeId) != null;
                case "PERSON" -> personMapper.selectById(scopeId) != null;
                default -> false;
            };
            if (!exists) {
                throw BizException.param("规则归属对象不存在");
            }
        }
        SchRestRule dup = mapper.selectOne(new LambdaQueryWrapper<SchRestRule>()
                .eq(SchRestRule::getScope, scope).eq(SchRestRule::getScopeId, scopeId));
        if (dup != null && (excludeId == null || !dup.getId().equals(excludeId))) {
            throw BizException.conflict("该对象已有规则配置，请直接编辑原规则");
        }
        req.setScope(scope);
        req.setScopeId(scopeId);
        req.setMaxShiftsPerDay(range(req.getMaxShiftsPerDay(), 1, 10, "每日最多班次数", 1));
        req.setMaxWeeklyHours(range(req.getMaxWeeklyHours(), 0, 168, "每周最大工时", 40));
        req.setMaxWeeklyDays(range(req.getMaxWeeklyDays(), 0, 7, "每周最大工作天数", 6));
        req.setMaxContinuousDays(range(req.getMaxContinuousDays(), 0, 366, "最大连续工作天数", 6));
        req.setMinRestHours(range(req.getMinRestHours(), 0, 72, "最小休息小时", 11));
        req.setNightRest(flag(req.getNightRest(), 1, "夜班后强制休息"));
        req.setMaxNightStreak(range(req.getMaxNightStreak(), 0, 60, "连续夜班上限", 3));
        req.setHolidayWorkAllowed(flag(req.getHolidayWorkAllowed(), 1, "节假日/周末可排"));
        req.setAllowSwap(flag(req.getAllowSwap(), 1, "是否允许调班"));
        req.setAllowConsecutive(flag(req.getAllowConsecutive(), 1, "是否允许连班"));
        req.setFixedRestWeekdays(normalizeWeekdays(req.getFixedRestWeekdays()));
        req.setHardCodes(normalizeHardCodes(req.getHardCodes()));
        if (!StringUtils.hasText(req.getRemark())) {
            req.setRemark(null);
        }
    }

    private Integer range(Integer v, int min, int max, String label, int def) {
        int n = v == null ? def : v;
        if (n < min || n > max) {
            throw BizException.param(label + "应在 " + min + "-" + max + " 之间");
        }
        return n;
    }

    private Integer flag(Integer v, int def, String label) {
        int n = v == null ? def : v;
        if (n != 0 && n != 1) {
            throw BizException.param(label + "只能为 0 或 1");
        }
        return n;
    }

    private String normalizeWeekdays(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        Set<Integer> set = new LinkedHashSet<>(SchConstants.parseWeekdays(text));
        if (set.isEmpty()) {
            // 输入了非法值
            for (String part : text.split("[,，\\s]+")) {
                if (!part.isBlank()) {
                    throw BizException.param("固定休息星期不合法（应为 1-7，1=周一…7=周日）");
                }
            }
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) {
                sb.append(",");
            }
            sb.append(w);
        }
        return sb.toString();
    }

    private String normalizeHardCodes(String text) {
        Set<String> set = new LinkedHashSet<>();
        if (StringUtils.hasText(text)) {
            for (String part : text.split("[,，\\s]+")) {
                String token = part.trim();
                if (token.isEmpty()) {
                    continue;
                }
                if (!SchConstants.RULE_ITEMS.containsKey(token)) {
                    throw BizException.param("未知的约束项：" + token);
                }
                set.add(token);
            }
        }
        return String.join(",", set);
    }

    private void apply(SchRestRule r, SchRestRule req) {
        r.setScope(req.getScope());
        r.setScopeId(req.getScopeId());
        r.setMaxShiftsPerDay(req.getMaxShiftsPerDay());
        r.setMaxWeeklyHours(req.getMaxWeeklyHours());
        r.setMaxWeeklyDays(req.getMaxWeeklyDays());
        r.setMaxContinuousDays(req.getMaxContinuousDays());
        r.setMinRestHours(req.getMinRestHours());
        r.setNightRest(req.getNightRest());
        r.setMaxNightStreak(req.getMaxNightStreak());
        r.setHolidayWorkAllowed(req.getHolidayWorkAllowed());
        r.setFixedRestWeekdays(req.getFixedRestWeekdays());
        r.setAllowSwap(req.getAllowSwap());
        r.setAllowConsecutive(req.getAllowConsecutive());
        r.setHardCodes(req.getHardCodes());
        r.setRemark(req.getRemark());
    }
}
