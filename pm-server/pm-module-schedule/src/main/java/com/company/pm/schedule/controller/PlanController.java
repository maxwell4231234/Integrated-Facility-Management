package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ApprovalRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchPlanService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schPlanController")
@RequestMapping("/api/schedule/plans")
public class PlanController {

    private final SchPlanService service;

    public PlanController(SchPlanService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "view")
    public R<List<SchVos.PlanVo>> list(@RequestParam(required = false) Integer year,
                                       @RequestParam(required = false) Integer month,
                                       @RequestParam(required = false) String status) {
        return R.ok(service.list(year, month, status));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "view")
    public R<SchVos.PlanVo> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping("/generate")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "generate", target = "sch_plan")
    public R<SchVos.SolveResponse> generate(@RequestBody GenerateRequest req) {
        return R.ok(service.generate(req));
    }

    @GetMapping("/{id}/validate")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "view")
    public R<SchVos.ValidateResultVo> validate(@PathVariable Long id) {
        return R.ok(service.validate(id));
    }

    @PostMapping("/{id}/submit")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "submit", target = "sch_plan")
    public R<Void> submit(@PathVariable Long id) {
        service.submitReview(id);
        return R.ok();
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "approve", target = "sch_plan")
    public R<SchVos.ValidateResultVo> approve(@PathVariable Long id,
                                              @RequestBody(required = false) ApprovalRequest req) {
        return R.ok(service.approve(id, req));
    }

    @PostMapping("/{id}/publish")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "publish", target = "sch_plan")
    public R<SchVos.ValidateResultVo> publish(@PathVariable Long id,
                                              @RequestBody(required = false) ApprovalRequest req) {
        return R.ok(service.publish(id, req == null ? null : req.getRemark()));
    }

    @PostMapping("/{id}/archive")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "archive", target = "sch_plan")
    public R<Void> archive(@PathVariable Long id) {
        service.archive(id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_plan")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @GetMapping("/diff")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "view")
    public R<SchVos.DiffVo> diff(@RequestParam Long leftId, @RequestParam Long rightId) {
        return R.ok(service.diff(leftId, rightId));
    }

    @GetMapping("/{id}/export")
    @RequirePermission(module = SchConstants.SUB_PLANS, action = "export")
    public void export(@PathVariable Long id, HttpServletResponse response) {
        service.export(id, response);
    }
}
