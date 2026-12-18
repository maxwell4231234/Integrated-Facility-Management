package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.request.WorkSaveRequest;
import com.company.pm.maintenance.dto.vo.AttachVo;
import com.company.pm.maintenance.dto.vo.DispatchVo;
import com.company.pm.maintenance.dto.vo.MntWorkLogVo;
import com.company.pm.maintenance.dto.vo.WorkVo;
import com.company.pm.maintenance.service.MntWorkService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 月度维保计划、现场登记、附件。
 */
@RestController
@RequestMapping("/api/maintenance/works")
public class WorkController {

    private final MntWorkService workService;

    public WorkController(MntWorkService workService) {
        this.workService = workService;
    }

    @GetMapping("/month")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<DispatchVo> month(@RequestParam(required = false) Integer year,
                               @RequestParam(required = false) Integer month,
                               @RequestParam(required = false) String system,
                               @RequestParam(required = false) String mode,
                               @RequestParam(required = false) String status,
                               @RequestParam(required = false) String keyword) {
        return R.ok(workService.month(year, month, system, mode, status, keyword));
    }

    @GetMapping("/month/grouped")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<Map<String, List<WorkVo>>> monthGrouped(@RequestParam(required = false) Integer year,
                                                     @RequestParam(required = false) Integer month,
                                                     @RequestParam(required = false) String system,
                                                     @RequestParam(required = false) String mode,
                                                     @RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String keyword) {
        return R.ok(workService.monthGrouped(year, month, system, mode, status, keyword));
    }

    @GetMapping("/due")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<List<WorkVo>> due(@RequestParam(required = false) Integer year,
                              @RequestParam(defaultValue = "7") Integer days) {
        return R.ok(workService.dueSoon(year, days == null ? 7 : days));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<WorkVo> get(@PathVariable Long id) {
        return R.ok(workService.get(id));
    }

    /** 现场登记：状态、完成日期、维保人、工单号、备注 */
    @PutMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "update", target = "mnt_work")
    public R<Void> save(@PathVariable Long id, @Valid @RequestBody WorkSaveRequest req) {
        workService.save(id, req);
        return R.ok();
    }

    @PostMapping("/{id}/complete")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "complete", target = "mnt_work")
    public R<Void> complete(@PathVariable Long id, @RequestBody(required = false) WorkSaveRequest req) {
        workService.complete(id, req);
        return R.ok();
    }

    /** 月度计划：把作业改到该月第 N 周 */
    @PostMapping("/{id}/week")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "move_week", target = "mnt_work")
    public R<Map<String, Object>> moveWeek(@PathVariable Long id, @RequestParam int week) {
        return R.ok(workService.moveToWeek(id, week));
    }

    @PostMapping("/{id}/delay")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "delay", target = "mnt_work")
    public R<Void> delay(@PathVariable Long id, @RequestBody(required = false) WorkSaveRequest req) {
        workService.delay(id, req);
        return R.ok();
    }

    @PostMapping("/{id}/undo")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "undo", target = "mnt_work")
    public R<Void> undo(@PathVariable Long id) {
        workService.undo(id);
        return R.ok();
    }

    /** 作业操作记录（完成/延期/撤销/保存/取消），按时间倒序 */
    @GetMapping("/{id}/logs")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<List<MntWorkLogVo>> logs(@PathVariable Long id) {
        return R.ok(workService.logs(id));
    }

    @GetMapping("/{id}/attachments")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "view")
    public R<List<AttachVo>> attachments(@PathVariable Long id) {
        return R.ok(workService.attachments(id));
    }

    @PostMapping("/{id}/attachments")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "upload", target = "mnt_work")
    public R<List<AttachVo>> upload(@PathVariable Long id,
                                    @RequestParam("files") MultipartFile[] files,
                                    @RequestParam(required = false, defaultValue = "photo") String kind) {
        return R.ok(workService.upload(id, files, kind));
    }

    @GetMapping("/export")
    @RequirePermission(module = MntConstants.SUB_WORKS, action = "export")
    @AuditLog(module = MntConstants.MODULE, action = "export", target = "mnt_work")
    public void export(@RequestParam(required = false) Integer year,
                       @RequestParam(required = false) Integer month,
                       HttpServletResponse response) {
        workService.exportMonth(year, month, response);
    }
}
