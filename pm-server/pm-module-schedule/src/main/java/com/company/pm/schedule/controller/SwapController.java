package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ApprovalRequest;
import com.company.pm.schedule.dto.request.SwapCreateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchSwapService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schSwapController")
@RequestMapping("/api/schedule/swaps")
public class SwapController {

    private final SchSwapService service;

    public SwapController(SchSwapService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "view")
    public R<List<SchVos.SwapVo>> list(@RequestParam(required = false) Long personId,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Long planId) {
        return R.ok(service.list(personId, status, planId));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "view")
    public R<SchVos.SwapVo> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping("/preview")
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "view")
    public R<SchVos.SwapVo> preview(@RequestBody SwapCreateRequest req) {
        return R.ok(service.preview(req));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_swap_request")
    public R<Long> create(@RequestBody SwapCreateRequest req) {
        return R.ok(service.create(req));
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "approve", target = "sch_swap_request")
    public R<SchVos.SwapVo> approve(@PathVariable Long id, @RequestBody ApprovalRequest req) {
        return R.ok(service.approve(id, req));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "cancel", target = "sch_swap_request")
    public R<Void> cancel(@PathVariable Long id) {
        service.cancel(id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_SWAPS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_swap_request")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
