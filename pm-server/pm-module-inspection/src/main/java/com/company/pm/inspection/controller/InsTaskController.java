package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsTaskQuery;
import com.company.pm.inspection.dto.request.InsManualTaskRequest;
import com.company.pm.inspection.dto.vo.InsTaskVo;
import com.company.pm.inspection.service.InsTaskGenService;
import com.company.pm.inspection.service.InsTaskService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 点检任务：列表 / 详情 / 现场操作 / 手工任务 / 手工补跑生成。
 *
 * <p>权限分档：认领、开始、转派、手工发起要 {@code execute}（点检员能干）；
 * 作废与强制释放另加 {@code @RequireManagePassword}（管理态，30 分钟有效）。
 */
@RestController("insTaskController")
@RequestMapping("/api/inspection/tasks")
public class InsTaskController {

    private final InsTaskGenService genService;
    private final InsTaskService taskService;

    public InsTaskController(InsTaskGenService genService, InsTaskService taskService) {
        this.genService = genService;
        this.taskService = taskService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "view")
    public R<PageResult<InsTaskVo>> page(InsTaskQuery q) {
        return R.ok(taskService.page(q));
    }

    /** 某业务日按计划 + 设备分组的任务数（回归脚本核对目标展开用） */
    @GetMapping("/count-by-plan")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "view")
    public R<List<Map<String, Object>>> countByPlan(@RequestParam String date) {
        return R.ok(taskService.countByPlan(LocalDate.parse(date.trim())));
    }

    /** 详情带操作轨迹（ins_task_log） */
    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "view")
    public R<InsTaskVo> detail(@PathVariable Long id) {
        return R.ok(taskService.detail(id));
    }

    /**
     * 手工补跑生成（定时任务在 00:05，现场要立刻重跑用它）。
     * 幂等：同一日期连调多次，任务数不变。
     *
     * @param date 业务日，缺省今天；传历史日期可补跑
     */
    @PostMapping("/generate")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_task")
    public R<InsTaskGenService.GenStat> generate(@RequestParam(required = false) String date) {
        LocalDate d = (date == null || date.isBlank()) ? LocalDate.now() : LocalDate.parse(date.trim());
        return R.ok(genService.generateFor(d));
    }

    /** 现场手工发起任务：plan_id 为空、source=MANUAL，不受 uk_ins_task_slot 约束 */
    @PostMapping
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_task")
    public R<Long> createManual(@RequestBody @Valid InsManualTaskRequest req) {
        return R.ok(taskService.createManual(req));
    }

    @PostMapping("/{id}/claim")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "claim", target = "ins_task")
    public R<Void> claim(@PathVariable Long id) {
        taskService.claim(id);
        return R.ok();
    }

    /** 转派：仅 PENDING，其余状态返回 13005（断言 14） */
    @PostMapping("/{id}/transfer")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "transfer", target = "ins_task")
    public R<Void> transfer(@PathVariable Long id,
                            @RequestParam Long toUserId,
                            @RequestParam(required = false) String note) {
        taskService.transfer(id, toUserId, note);
        return R.ok();
    }

    /** 开始执行：PENDING → IN_PROGRESS，重复调用幂等 */
    @PostMapping("/{id}/start")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "start", target = "ins_task")
    public R<Void> start(@PathVariable Long id) {
        taskService.start(id);
        return R.ok();
    }

    /** 作废：需管理态；PENDING / IN_PROGRESS 可作废，已结束的一律 13005 */
    @PostMapping("/{id}/void")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "write")
    @RequireManagePassword
    @AuditLog(module = InsConstants.MODULE, action = "void", target = "ins_task")
    public R<Void> voidTask(@PathVariable Long id, @RequestParam String reason) {
        taskService.voidTask(id, reason);
        return R.ok();
    }

    /** 强制释放回待认领：需管理态；仅 PENDING */
    @PostMapping("/{id}/release")
    @RequirePermission(module = InsConstants.SUB_TASKS, action = "write")
    @RequireManagePassword
    @AuditLog(module = InsConstants.MODULE, action = "release", target = "ins_task")
    public R<Void> release(@PathVariable Long id, @RequestParam(required = false) String note) {
        taskService.release(id, note);
        return R.ok();
    }
}
