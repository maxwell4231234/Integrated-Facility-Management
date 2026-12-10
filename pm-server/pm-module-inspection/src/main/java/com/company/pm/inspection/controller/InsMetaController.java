package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsGroupVo;
import com.company.pm.inspection.dto.vo.InsItemVo;
import com.company.pm.inspection.dto.vo.InsTplVo;
import com.company.pm.inspection.service.InsGroupService;
import com.company.pm.inspection.service.InsItemService;
import com.company.pm.inspection.service.InsTplService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 下拉、字典、角标。前端一次拿全，省得每个页面各拉一遍字典。
 * 权限只要求 view —— 点检员也要能选模板、看选项。
 */
@RestController("insMetaController")
@RequestMapping("/api/inspection/meta")
public class InsMetaController {

    private final InsGroupService groupService;
    private final InsItemService itemService;
    private final InsTplService tplService;

    public InsMetaController(InsGroupService groupService,
                             InsItemService itemService,
                             InsTplService tplService) {
        this.groupService = groupService;
        this.itemService = itemService;
        this.tplService = tplService;
    }

    /** 全部枚举：六类项目、四种判定、六种周期、任务/异常状态与等级等 */
    @GetMapping("/dicts")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<Map<String, Object>> dicts() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemTypes", InsConstants.ITEM_TYPES);
        m.put("judgeTypes", InsConstants.JUDGE_TYPES);
        m.put("judgeResults", InsConstants.JUDGE_RESULTS);
        m.put("cycleTypes", InsConstants.CYCLE_TYPES);
        m.put("taskStatuses", InsConstants.TASK_STATUSES);
        m.put("taskSources", InsConstants.TASK_SOURCES);
        m.put("targetTypes", InsConstants.TARGET_TYPES);
        m.put("assigneeTypes", InsConstants.ASSIGNEE_TYPES);
        m.put("issueStatuses", InsConstants.ISSUE_STATUSES);
        m.put("issueLevels", InsConstants.ISSUE_LEVELS);
        m.put("issueSources", InsConstants.ISSUE_SOURCES);
        m.put("tplStatuses", InsConstants.TPL_STATUSES);
        m.put("monthMaxDay", InsConstants.MONTH_MAX_DAY);
        return R.ok(m);
    }

    @GetMapping("/groups")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<List<InsGroupVo>> groups() {
        return R.ok(groupService.options());
    }

    /** 只返回有已发布版本的模板 —— 计划只能挂这种，否则生成不出任务 */
    @GetMapping("/templates")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<List<InsTplVo>> templates() {
        return R.ok(tplService.options());
    }

    @GetMapping("/items")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<List<InsItemVo>> items(@RequestParam(required = false) String itemType) {
        return R.ok(itemService.options(itemType));
    }

    /** 首页待办角标：S3 接任务表，这里先给 0，前端不用改结构 */
    @GetMapping("/todo-count")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<Map<String, Object>> todoCount() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("todo", 0);
        m.put("timeout", 0);
        m.put("issue", 0);
        return R.ok(m);
    }
}
