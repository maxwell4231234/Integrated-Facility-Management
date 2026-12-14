package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsRecordQuery;
import com.company.pm.inspection.dto.request.InsRecordReviseRequest;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest;
import com.company.pm.inspection.dto.vo.InsRecordVo;
import com.company.pm.inspection.service.InsRecordService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 点检记录：提交 / 列表 / 详情 / 修订。
 *
 * <p>权限分档：提交用 {@code execute}（点检员就能交），列表与详情用 {@code view}；
 * 修订动的是<b>已完成的记录</b>，用 {@code write} + {@code @RequireManagePassword}
 * （管理态 30 分钟有效）—— 现场不能自己改自己填过的数。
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

    /** 列表：默认只返回最新版本（{@code superseded=0}），{@code includeHistory=1} 才带被修订的旧版 */
    @GetMapping
    @RequirePermission(module = InsConstants.SUB_RECORDS, action = "view")
    public R<PageResult<InsRecordVo>> page(InsRecordQuery q) {
        return R.ok(recordService.page(q));
    }

    /** 详情：明细（逐项值 / 判定 / 异常说明）+ 照片 */
    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_RECORDS, action = "view")
    public R<InsRecordVo> detail(@PathVariable Long id) {
        return R.ok(recordService.detail(id));
    }

    /**
     * 提交点检记录。一次事务写任务状态、记录、明细、照片；{@code clientRecordId} 相同则返回首次那条。
     */
    @PostMapping
    @RequirePermission(module = InsConstants.SUB_RECORDS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "submit", target = "ins_record")
    public R<InsRecordVo> submit(@Valid @RequestBody InsRecordSubmitRequest req) {
        return R.ok(recordService.submit(req));
    }

    /**
     * 修订记录（管理态）：旧记录置 {@code superseded=1} 并指向新记录，新记录 {@code revision+1}。
     * 只能修最新一版，修旧版返回 13008。
     */
    @PostMapping("/{id}/revise")
    @RequirePermission(module = InsConstants.SUB_RECORDS, action = "write")
    @RequireManagePassword
    @AuditLog(module = InsConstants.MODULE, action = "revise", target = "ins_record")
    public R<InsRecordVo> revise(@PathVariable Long id, @Valid @RequestBody InsRecordReviseRequest req) {
        return R.ok(recordService.revise(id, req));
    }
}
