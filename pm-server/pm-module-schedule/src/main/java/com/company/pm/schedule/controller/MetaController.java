package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchPersonService;
import com.company.pm.schedule.service.SchPositionService;
import com.company.pm.schedule.service.SchQualificationService;
import com.company.pm.schedule.service.SchShiftTemplateService;
import com.company.pm.schedule.service.SchTeamService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 排班基础字典与标签：页面打开时一次取全。 */
@RestController("schMetaController")
@RequestMapping("/api/schedule/meta")
public class MetaController {

    private final SchTeamService teamService;
    private final SchPositionService positionService;
    private final SchPersonService personService;
    private final SchShiftTemplateService shiftService;
    private final SchQualificationService qualificationService;

    public MetaController(SchTeamService teamService, SchPositionService positionService,
                          SchPersonService personService, SchShiftTemplateService shiftService,
                          SchQualificationService qualificationService) {
        this.teamService = teamService;
        this.positionService = positionService;
        this.personService = personService;
        this.shiftService = shiftService;
        this.qualificationService = qualificationService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("teams", teamService.list());
        vo.put("positions", positionService.list(null, null, null));
        vo.put("persons", personService.list(null, null, null, null, null));
        vo.put("shifts", shiftService.list(null));
        vo.put("qualifications", qualificationService.list());
        vo.put("colors", new ArrayList<>(Arrays.asList(SchConstants.COLORS)));
        return R.ok(vo);
    }

    @GetMapping("/labels")
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<Map<String, Object>> labels() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("teamTypes", SchConstants.options(SchConstants.TEAM_TYPES));
        map.put("employmentStatus", SchConstants.options(SchConstants.EMPLOYMENT_STATUS));
        map.put("ruleScopes", SchConstants.options(SchConstants.RULE_SCOPES));
        map.put("templateTypes", SchConstants.options(SchConstants.TEMPLATE_TYPES));
        map.put("leaveTypes", SchConstants.options(SchConstants.LEAVE_TYPES));
        map.put("leaveStatuses", SchConstants.options(SchConstants.LEAVE_STATUS));
        map.put("swapTypes", SchConstants.options(SchConstants.SWAP_TYPES));
        map.put("swapStatuses", SchConstants.options(SchConstants.SWAP_STATUS));
        map.put("planStatuses", SchConstants.options(SchConstants.PLAN_STATUS));
        map.put("assignmentStatuses", SchConstants.options(SchConstants.ASSIGN_STATUS));
        map.put("sources", SchConstants.options(SchConstants.SOURCES));
        map.put("changeTypes", SchConstants.options(SchConstants.CHANGE_TYPES));
        map.put("changeStatuses", SchConstants.options(SchConstants.CHANGE_STATUS));
        map.put("noticeKinds", SchConstants.options(SchConstants.NOTICE_KINDS));
        map.put("holidayTypes", SchConstants.options(SchConstants.HOLIDAY_TYPES));
        map.put("solveStatus", SchConstants.options(SchConstants.SOLVE_STATUS));
        map.put("ruleItems", SchConstants.options(SchConstants.RULE_ITEMS));
        List<Map<String, Object>> weekdays = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("value", i);
            w.put("label", SchConstants.weekdayCn(i));
            weekdays.add(w);
        }
        map.put("weekdays", weekdays);
        map.put("colors", new ArrayList<>(Arrays.asList(SchConstants.COLORS)));
        return R.ok(map);
    }
}
