package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest;
import com.company.pm.inspection.dto.vo.InsRecordVo;
import com.company.pm.inspection.service.InsRecordService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 点检记录：提交。
 *
 * <p>用 {@code execute} 权限（点检员就能交），执行人归属由服务端判：
 * 任务分给了别人 → 13005；无主任务 → 顺手认领给当前用户。
 *
 * <p>照片归属不靠权限，靠 {@code InsPhotoService.bindToRecord} 逐张核
 * {@code created_by == 当前执行人}（拿别人的 photoId 拼记录 → 1006）。
 */
@RestController("insRecordController")
@RequestMapping("/api/inspection/records")
public class InsRecordController {

    private final InsRecordService recordService;

    public InsRecordController(InsRecordService recordService) {
        this.recordService = recordService;
    }

    /**
     * 提交点检记录。一次事务写任务状态、记录、明细、照片；{@code clientRecordId} 相同则返回首次那条。
     */
    @PostMapping
    @RequirePermission(module = InsConstants.MODULE, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "submit", target = "ins_record")
    public R<InsRecordVo> submit(@Valid @RequestBody InsRecordSubmitRequest req) {
        return R.ok(recordService.submit(req));
    }
}
