package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsPlanQuery;
import com.company.pm.inspection.dto.request.InsPlanSaveRequest;
import com.company.pm.inspection.dto.vo.InsPlanVo;
import com.company.pm.inspection.service.InsPlanService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 点检计划 */
@RestController("insPlanController")
@RequestMapping("/api/inspection/plans")
public class InsPlanController {

    private final InsPlanService planService;

    public InsPlanController(InsPlanService planService) {
        this.planService = planService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "view")
    public R<PageResult<InsPlanVo>> page(InsPlanQuery q) {
        return R.ok(planService.page(q));
    }

    @GetMapping("/options")
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "view")
    public R<List<InsPlanVo>> options() {
        return R.ok(planService.options());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "view")
    public R<InsPlanVo> detail(@PathVariable Long id) {
        return R.ok(planService.detail(id));
    }

    @PostMapping
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_plan")
    public R<Long> create(@RequestBody @Valid InsPlanSaveRequest req) {
        return R.ok(planService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_plan")
    public R<Void> update(@PathVariable Long id, @RequestBody @Valid InsPlanSaveRequest req) {
        planService.update(id, req);
        return R.ok();
    }

    /** 启停用：停用后不再生成，已生成的未执行任务不自动作废（由设备状态巡检与人工处理） */
    @PutMapping("/{id}/active")
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_plan")
    public R<Void> setActive(@PathVariable Long id, @RequestParam Integer active) {
        planService.setActive(id, active);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_PLANS, action = "delete")
    @AuditLog(module = InsConstants.MODULE, action = "delete", target = "ins_plan")
    public R<Void> delete(@PathVariable Long id) {
        planService.delete(id);
        return R.ok();
    }
}
