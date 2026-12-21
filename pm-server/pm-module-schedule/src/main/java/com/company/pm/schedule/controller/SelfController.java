package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.LeaveSaveRequest;
import com.company.pm.schedule.dto.request.SwapCreateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchSelfService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController("schSelfController")
@RequestMapping("/api/schedule/self")
public class SelfController {

    private final SchSelfService service;

    public SelfController(SchSelfService service) {
        this.service = service;
    }

    @GetMapping("/profile")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<SchVos.SelfProfileVo> profile() {
        return R.ok(service.profile());
    }

    @GetMapping("/schedules")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<SchVos.BoardVo> schedules(@RequestParam(required = false) Integer year,
                                       @RequestParam(required = false) Integer month) {
        return R.ok(service.myBoard(year, month));
    }

    @PostMapping("/schedules/confirm")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-confirm", target = "sch_assignment")
    public R<Integer> confirm(@RequestBody Map<String, Object> body) {
        return R.ok(service.confirm(body));
    }

    @GetMapping("/leaves")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<List<SchVos.LeaveVo>> leaves() {
        return R.ok(service.myLeaves());
    }

    @PostMapping("/leaves")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-leave", target = "sch_leave_request")
    public R<Long> applyLeave(@RequestBody LeaveSaveRequest req) {
        return R.ok(service.applyLeave(req));
    }

    @PostMapping("/leaves/{id}/cancel")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-cancel-leave", target = "sch_leave_request")
    public R<Void> cancelLeave(@PathVariable Long id) {
        service.cancelLeave(id);
        return R.ok();
    }

    @GetMapping("/swaps")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<List<SchVos.SwapVo>> swaps() {
        return R.ok(service.mySwaps());
    }

    @PostMapping("/swaps/preview")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<SchVos.SwapVo> previewSwap(@RequestBody SwapCreateRequest req) {
        return R.ok(service.previewSwap(req));
    }

    @PostMapping("/swaps")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-swap", target = "sch_swap_request")
    public R<Long> createSwap(@RequestBody SwapCreateRequest req) {
        return R.ok(service.createSwap(req));
    }

    @PostMapping("/swaps/{id}/cancel")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-cancel-swap", target = "sch_swap_request")
    public R<Void> cancelSwap(@PathVariable Long id) {
        service.cancelSwap(id);
        return R.ok();
    }

    @GetMapping("/notices")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "view")
    public R<List<SchVos.NoticeVo>> notices() {
        return R.ok(service.myNotices());
    }

    @PostMapping("/notices/{id}/read")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-read", target = "sch_notice")
    public R<Void> readNotice(@PathVariable Long id) {
        service.readNotice(id);
        return R.ok();
    }

    @PostMapping("/notices/read-all")
    @RequirePermission(module = SchConstants.SUB_SELF, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "self-read-all", target = "sch_notice")
    public R<Integer> readAllNotices() {
        return R.ok(service.readAllNotices());
    }
}
