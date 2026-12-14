package com.company.pm.training.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.request.RecordSaveRequest;
import com.company.pm.training.dto.vo.RecordVo;
import com.company.pm.training.service.TrnRecordService;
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

/**
 * 培训实施记录。列表挂在计划下（一个计划多条），单条维护走 /records/{id}。
 */
@RestController("trnRecordController")
@RequestMapping("/api/training")
public class RecordController {

    private final TrnRecordService recordService;

    public RecordController(TrnRecordService recordService) {
        this.recordService = recordService;
    }

    @GetMapping("/plans/{planId}/records")
    @RequirePermission(module = TrnConstants.SUB_RECORDS, action = "view")
    public R<List<RecordVo>> list(@PathVariable Long planId) {
        return R.ok(recordService.listByPlan(planId));
    }

    @PostMapping("/plans/{planId}/records")
    @RequirePermission(module = TrnConstants.SUB_RECORDS, action = "write")
    @AuditLog(module = TrnConstants.MODULE, action = "record_create", target = "trn_record")
    public R<Long> create(@PathVariable Long planId, @Valid @RequestBody RecordSaveRequest req) {
        return R.ok(recordService.create(planId, req));
    }

    @PutMapping("/records/{id}")
    @RequirePermission(module = TrnConstants.SUB_RECORDS, action = "write")
    @AuditLog(module = TrnConstants.MODULE, action = "record_update", target = "trn_record")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody RecordSaveRequest req) {
        recordService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/records/{id}")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.SUB_RECORDS, action = "delete")
    @AuditLog(module = TrnConstants.MODULE, action = "record_delete", target = "trn_record")
    public R<Void> delete(@PathVariable Long id) {
        recordService.delete(id);
        return R.ok();
    }
}
