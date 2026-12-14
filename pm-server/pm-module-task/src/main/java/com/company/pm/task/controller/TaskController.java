package com.company.pm.task.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.task.constant.TskConstants;
import com.company.pm.task.dto.query.TaskQuery;
import com.company.pm.task.dto.request.ProgressRequest;
import com.company.pm.task.dto.request.ProgressRollbackRequest;
import com.company.pm.task.dto.request.TaskSaveRequest;
import com.company.pm.task.dto.vo.TaskImportResultVo;
import com.company.pm.task.dto.vo.TaskVo;
import com.company.pm.task.service.TskTaskService;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 工程任务：CRUD、开始、进度上报/回退、完成、取消、导入导出、到期提醒。
 */
@RestController("tskTaskController")
@RequestMapping("/api/task/tasks")
public class TaskController {

    private final TskTaskService taskService;

    public TaskController(TskTaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "view")
    public R<PageResult<TaskVo>> page(TaskQuery query) {
        return R.ok(taskService.page(query));
    }

    @GetMapping("/expiring")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "view")
    public R<List<TaskVo>> expiring(@RequestParam(required = false) Integer days) {
        return R.ok(taskService.expiring(days));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "view")
    public R<TaskVo> get(@PathVariable Long id) {
        return R.ok(taskService.get(id));
    }

    @PostMapping
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "create", target = "tsk_task")
    public R<Long> create(@Valid @RequestBody TaskSaveRequest req) {
        return R.ok(taskService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "update", target = "tsk_task")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody TaskSaveRequest req) {
        taskService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "delete")
    @AuditLog(module = TskConstants.MODULE, action = "delete", target = "tsk_task")
    public R<Void> delete(@PathVariable Long id) {
        taskService.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/start")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "start", target = "tsk_task")
    public R<TaskVo> start(@PathVariable Long id) {
        return R.ok(taskService.start(id));
    }

    @PostMapping("/{id}/progress")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "report_progress", target = "tsk_task")
    public R<TaskVo> reportProgress(@PathVariable Long id, @Valid @RequestBody ProgressRequest req) {
        return R.ok(taskService.reportProgress(id, req));
    }

    @PostMapping("/{id}/progress-rollback")
    @RequireManagePassword
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "rollback_progress", target = "tsk_task")
    public R<TaskVo> rollbackProgress(@PathVariable Long id, @Valid @RequestBody ProgressRollbackRequest req) {
        return R.ok(taskService.rollbackProgress(id, req));
    }

    @PostMapping("/{id}/complete")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "complete", target = "tsk_task")
    public R<TaskVo> complete(@PathVariable Long id) {
        return R.ok(taskService.complete(id));
    }

    @PostMapping("/{id}/cancel")
    @RequireManagePassword
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "delete")
    @AuditLog(module = TskConstants.MODULE, action = "cancel", target = "tsk_task")
    public R<Void> cancel(@PathVariable Long id, @RequestParam String reason) {
        taskService.cancel(id, reason);
        return R.ok();
    }

    @GetMapping("/export")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "export")
    @AuditLog(module = TskConstants.MODULE, action = "export", target = "tsk_task")
    public void export(TaskQuery query, HttpServletResponse response) {
        taskService.export(query, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "import")
    @AuditLog(module = TskConstants.MODULE, action = "download_template", target = "tsk_task")
    public void template(HttpServletResponse response) {
        taskService.template(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = TskConstants.SUB_TASKS, action = "import")
    @AuditLog(module = TskConstants.MODULE, action = "import", target = "tsk_task")
    public R<TaskImportResultVo> importTasks(@RequestParam("file") MultipartFile file,
                                             @RequestParam(required = false, defaultValue = "false") boolean overwrite) {
        return R.ok(taskService.importTasks(file, overwrite));
    }
}
