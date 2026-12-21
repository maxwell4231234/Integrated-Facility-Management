package com.company.pm.schedule.service;

import com.company.pm.schedule.engine.EffectiveRule;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchRestRule;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作休息规则解析：优先级「人员 &gt; 岗位 &gt; 班组 &gt; 全局」，逐字段取最高优先级的值；
 * 每个约束项是否硬约束跟随提供该字段的那条规则（人员资料覆盖项默认硬）。
 */
@Component
public class SchRuleResolver {

    private static final String[] FIELDS = {
            "maxShiftsPerDay", "maxWeeklyHours", "maxWeeklyDays", "maxContinuousDays",
            "minRestHours", "nightRest", "maxNightStreak", "holidayWorkAllowed",
            "fixedRestWeekdays", "allowSwap", "allowConsecutive"
    };

    private static final Map<String, String> FIELD_CODE = Map.of(
            "maxShiftsPerDay", "maxShiftsPerDay",
            "maxWeeklyHours", "maxWeeklyHours",
            "maxWeeklyDays", "maxWeeklyDays",
            "maxContinuousDays", "maxContinuousDays",
            "minRestHours", "minRestHours",
            "nightRest", "nightRest",
            "maxNightStreak", "maxNightStreak",
            "holidayWorkAllowed", "holidayWork",
            "fixedRestWeekdays", "fixedRest"
    );

    /** 取全量规则转成按 "SCOPE:id" 索引的 map，供批量解析复用 */
    public Map<String, SchRestRule> index(List<SchRestRule> rules) {
        Map<String, SchRestRule> map = new HashMap<>();
        for (SchRestRule r : rules) {
            if (r.getScope() == null) {
                continue;
            }
            map.put(r.getScope() + ":" + (r.getScopeId() == null ? 0L : r.getScopeId()), r);
        }
        return map;
    }

    public Resolved resolve(SchPerson person, SchPosition position, Map<String, SchRestRule> ruleIndex) {
        List<Layer> layers = buildLayers(person, position, ruleIndex);
        EffectiveRule out = new EffectiveRule();
        out.setHardCodes(new HashSet<>());
        Map<String, String> sources = new LinkedHashMap<>();
        for (String field : FIELDS) {
            for (Layer layer : layers) {
                Object val = layer.values.get(field);
                if (val == null) {
                    continue;
                }
                apply(out, field, val);
                String code = FIELD_CODE.get(field);
                if (code != null) {
                    if (layer.hardCodes.contains(code)) {
                        out.getHardCodes().add(code);
                    } else {
                        out.getHardCodes().remove(code);
                    }
                }
                sources.put(field, layer.source);
                break;
            }
        }
        // 请假期间不可排：恒为硬约束（PRD 5.1 第 3 条）
        out.getHardCodes().add("leaveBlock");
        Resolved res = new Resolved();
        res.rule = out;
        res.sources = sources;
        return res;
    }

    public EffectiveRule resolveRule(SchPerson person, SchPosition position, Map<String, SchRestRule> ruleIndex) {
        return resolve(person, position, ruleIndex).rule;
    }

    private void apply(EffectiveRule out, String field, Object val) {
        switch (field) {
            case "maxShiftsPerDay" -> out.setMaxShiftsPerDay((Integer) val);
            case "maxWeeklyHours" -> out.setMaxWeeklyHours((Integer) val);
            case "maxWeeklyDays" -> out.setMaxWeeklyDays((Integer) val);
            case "maxContinuousDays" -> out.setMaxContinuousDays((Integer) val);
            case "minRestHours" -> out.setMinRestHours((Integer) val);
            case "nightRest" -> out.setNightRest((Integer) val);
            case "maxNightStreak" -> out.setMaxNightStreak((Integer) val);
            case "holidayWorkAllowed" -> out.setHolidayWorkAllowed((Integer) val);
            case "fixedRestWeekdays" -> out.setFixedRestWeekdays((String) val);
            case "allowSwap" -> out.setAllowSwap((Integer) val);
            case "allowConsecutive" -> out.setAllowConsecutive((Integer) val);
            default -> {
            }
        }
    }

    private List<Layer> buildLayers(SchPerson person, SchPosition position, Map<String, SchRestRule> index) {
        List<Layer> layers = new ArrayList<>();
        SchRestRule personRule = person == null ? null : index.get("PERSON:" + person.getId());
        SchRestRule positionRule = position == null ? null : index.get("POSITION:" + position.getId());
        Long teamId = person != null && person.getTeamId() != null ? person.getTeamId()
                : (position == null ? null : position.getTeamId());
        SchRestRule teamRule = teamId == null ? null : index.get("TEAM:" + teamId);
        SchRestRule globalRule = index.get("GLOBAL:0");

        // 1) 人员规则
        if (personRule != null) {
            layers.add(fromRule(personRule, "人员规则(" + person.getName() + ")"));
        }
        // 2) 人员资料里的个人约束 / 偏好
        if (person != null) {
            Layer pl = new Layer("人员资料(" + person.getName() + ")");
            Set<String> hard = new HashSet<>(List.of(
                    "maxWeeklyHours", "maxContinuousDays", "minRestHours", "holidayWork", "leaveBlock"));
            if (personRule != null) {
                hard = personRuleHard(personRule);
            }
            pl.hardCodes = hard;
            if (person.getMaxWeeklyHours() != null) {
                pl.values.put("maxWeeklyHours", person.getMaxWeeklyHours());
            }
            if (person.getMaxContinuousDays() != null) {
                pl.values.put("maxContinuousDays", person.getMaxContinuousDays());
            }
            if (person.getMinRestHours() != null) {
                pl.values.put("minRestHours", person.getMinRestHours());
            }
            if (person.getHolidayWork() != null && person.getHolidayWork() == 0) {
                pl.values.put("holidayWorkAllowed", 0);
            }
            if (!pl.values.isEmpty()) {
                layers.add(pl);
            }
        }
        // 3) 岗位规则
        if (positionRule != null) {
            layers.add(fromRule(positionRule, "岗位规则(" + position.getName() + ")"));
        }
        // 4) 岗位资料（最大连续夜班 / 最小休息）
        if (position != null) {
            Layer posLayer = new Layer("岗位资料(" + position.getName() + ")");
            posLayer.hardCodes = new HashSet<>(List.of("maxNightStreak", "minRestHours"));
            if (position.getMaxNightStreak() != null && position.getMaxNightStreak() > 0) {
                posLayer.values.put("maxNightStreak", position.getMaxNightStreak());
            }
            if (position.getMinRestHours() != null && position.getMinRestHours() > 0) {
                posLayer.values.put("minRestHours", position.getMinRestHours());
            }
            if (!posLayer.values.isEmpty()) {
                layers.add(posLayer);
            }
        }
        // 5) 班组规则
        if (teamRule != null) {
            layers.add(fromRule(teamRule, "班组规则"));
        }
        // 6) 全局规则
        if (globalRule != null) {
            layers.add(fromRule(globalRule, "全局规则"));
        }
        // 7) 内置默认
        EffectiveRule def = new EffectiveRule();
        Layer defLayer = new Layer("内置默认");
        defLayer.hardCodes = new HashSet<>(def.getHardCodes());
        defLayer.values.put("maxShiftsPerDay", def.getMaxShiftsPerDay());
        defLayer.values.put("maxWeeklyHours", def.getMaxWeeklyHours());
        defLayer.values.put("maxWeeklyDays", def.getMaxWeeklyDays());
        defLayer.values.put("maxContinuousDays", def.getMaxContinuousDays());
        defLayer.values.put("minRestHours", def.getMinRestHours());
        defLayer.values.put("nightRest", def.getNightRest());
        defLayer.values.put("maxNightStreak", def.getMaxNightStreak());
        defLayer.values.put("holidayWorkAllowed", def.getHolidayWorkAllowed());
        defLayer.values.put("fixedRestWeekdays", def.getFixedRestWeekdays());
        defLayer.values.put("allowSwap", def.getAllowSwap());
        defLayer.values.put("allowConsecutive", def.getAllowConsecutive());
        layers.add(defLayer);
        return layers;
    }

    private Set<String> personRuleHard(SchRestRule rule) {
        Set<String> set = new HashSet<>();
        if (rule.getHardCodes() != null) {
            for (String part : rule.getHardCodes().split("[,，\\s]+")) {
                if (!part.isBlank()) {
                    set.add(part.trim());
                }
            }
        }
        if (set.isEmpty()) {
            set.addAll(new EffectiveRule().getHardCodes());
        }
        return set;
    }

    private Layer fromRule(SchRestRule r, String source) {
        Layer l = new Layer(source);
        l.hardCodes = new HashSet<>();
        if (r.getHardCodes() != null) {
            for (String part : r.getHardCodes().split("[,，\\s]+")) {
                if (!part.isBlank()) {
                    l.hardCodes.add(part.trim());
                }
            }
        }
        l.values.put("maxShiftsPerDay", r.getMaxShiftsPerDay());
        l.values.put("maxWeeklyHours", r.getMaxWeeklyHours());
        l.values.put("maxWeeklyDays", r.getMaxWeeklyDays());
        l.values.put("maxContinuousDays", r.getMaxContinuousDays());
        l.values.put("minRestHours", r.getMinRestHours());
        l.values.put("nightRest", r.getNightRest());
        l.values.put("maxNightStreak", r.getMaxNightStreak());
        l.values.put("holidayWorkAllowed", r.getHolidayWorkAllowed());
        if (r.getFixedRestWeekdays() != null) {
            l.values.put("fixedRestWeekdays", r.getFixedRestWeekdays());
        }
        l.values.put("allowSwap", r.getAllowSwap());
        l.values.put("allowConsecutive", r.getAllowConsecutive());
        return l;
    }

    private static class Layer {
        final String source;
        final Map<String, Object> values = new HashMap<>();
        Set<String> hardCodes = new HashSet<>();

        Layer(String source) {
            this.source = source;
        }
    }

    public static class Resolved {
        public EffectiveRule rule;
        public Map<String, String> sources = new LinkedHashMap<>();
    }
}
