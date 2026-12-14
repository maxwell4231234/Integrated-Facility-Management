package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsBaseQuery;
import com.company.pm.inspection.dto.request.InsGroupSaveRequest;
import com.company.pm.inspection.dto.vo.InsGroupVo;
import com.company.pm.inspection.service.InsGroupService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 点检分组与成员 */
@RestController("insGroupController")
@RequestMapping("/api/inspection/groups")
public class InsGroupController {

    private final InsGroupService groupService;

    public InsGroupController(InsGroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "view")
    public R<PageResult<InsGroupVo>> page(InsBaseQuery q) {
        return R.ok(groupService.page(q));
    }

    /** 下拉：只返回启用的分组（计划里选执行分组用） */
    @GetMapping("/options")
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "view")
    public R<List<InsGroupVo>> options() {
        return R.ok(groupService.options());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "view")
    public R<InsGroupVo> detail(@PathVariable Long id) {
        return R.ok(groupService.detail(id));
    }

    @PostMapping
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_group")
    public R<Long> create(@RequestBody @Valid InsGroupSaveRequest req) {
        return R.ok(groupService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_group")
    public R<Void> update(@PathVariable Long id, @RequestBody @Valid InsGroupSaveRequest req) {
        groupService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_GROUPS, action = "delete")
    @AuditLog(module = InsConstants.MODULE, action = "delete", target = "ins_group")
    public R<Void> delete(@PathVariable Long id) {
        groupService.delete(id);
        return R.ok();
    }
}
