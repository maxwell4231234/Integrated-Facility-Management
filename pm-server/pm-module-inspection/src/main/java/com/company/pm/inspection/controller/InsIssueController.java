package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsIssueQuery;
import com.company.pm.inspection.dto.request.InsIssueActionRequest;
import com.company.pm.inspection.dto.request.InsIssueCreateRequest;
import com.company.pm.inspection.dto.vo.InsIssueVo;
import com.company.pm.inspection.service.InsIssueService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 点检异常单：列表 / 详情 / 人工上报 / 状态机六个动作。
 *
 * <p>权限分档（{@code inspection.issues} 子模块，目录里登记 VIEW / WRITE / AUDIT）：
 * <ul>
 *   <li>列表、详情：{@code view}</li>
 *   <li>人工上报、受理（ack）、开始（start）、处理完成（resolve）、驳回（reject）、取消（cancel）：{@code write}</li>
 *   <li><b>关闭（close）：{@code audit}</b> —— 无此权限返回 1006（验收断言 16）</li>
 * </ul>
 *
 * <p>非法状态迁移统一 {@code 13011}，由 {@link InsIssueService#transit} 返回。
 */
@RestController("insIssueController")
@RequestMapping("/api/inspection/issues")
public class InsIssueController {

    private final InsIssueService issueService;

    public InsIssueController(InsIssueService issueService) {
        this.issueService = issueService;
    }

    /** 列表：状态 / 等级 / 来源 / 设备 / 日期 / 关键字筛选 */
    @GetMapping
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "view")
    public R<PageResult<InsIssueVo>> page(InsIssueQuery q) {
        return R.ok(issueService.page(q));
    }

    /** 详情：带处理时间轴（ins_issue_log 正序） */
    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "view")
    public R<InsIssueVo> detail(@PathVariable Long id) {
        return R.ok(issueService.detail(id));
    }

    /** 人工上报（source=MANUAL）：现场发现的问题，必须指定设备 */
    @PostMapping
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create-issue", target = "ins_issue")
    public R<InsIssueVo> create(@Valid @RequestBody InsIssueCreateRequest req) {
        return R.ok(issueService.createManual(req));
    }

    /** 受理：OPEN → ACK，可填预计完成时间；受理人缺省为当前操作人 */
    @PostMapping("/{id}/ack")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "ack-issue", target = "ins_issue")
    public R<InsIssueVo> ack(@PathVariable Long id,
                             @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_ACK, req));
    }

    /** 开始处理：ACK → PROCESSING */
    @PostMapping("/{id}/start")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "start-issue", target = "ins_issue")
    public R<InsIssueVo> start(@PathVariable Long id,
                               @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_START, req));
    }

    /** 处理完成：PROCESSING → RESOLVED，必须填处理结果 */
    @PostMapping("/{id}/resolve")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "resolve-issue", target = "ins_issue")
    public R<InsIssueVo> resolve(@PathVariable Long id,
                                 @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_RESOLVE, req));
    }

    /** 关闭：RESOLVED → CLOSED，必须填确认意见；<b>需要 audit 权限</b> */
    @PostMapping("/{id}/close")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "audit")
    @AuditLog(module = InsConstants.MODULE, action = "close-issue", target = "ins_issue")
    public R<InsIssueVo> close(@PathVariable Long id,
                               @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_CLOSE, req));
    }

    /** 驳回：RESOLVED → PROCESSING，必须填原因（退回处理人重做） */
    @PostMapping("/{id}/reject")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "reject-issue", target = "ins_issue")
    public R<InsIssueVo> reject(@PathVariable Long id,
                                @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_REJECT, req));
    }

    /** 取消：OPEN / ACK / PROCESSING → CANCELLED（误报、重复上报时用） */
    @PostMapping("/{id}/cancel")
    @RequirePermission(module = InsConstants.SUB_ISSUES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "cancel-issue", target = "ins_issue")
    public R<InsIssueVo> cancel(@PathVariable Long id,
                                @RequestBody(required = false) InsIssueActionRequest req) {
        return R.ok(issueService.transit(id, InsConstants.ISSUE_ACT_CANCEL, req));
    }
}
