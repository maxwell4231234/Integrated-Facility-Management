package com.company.pm.training.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.query.PlanQuery;
import com.company.pm.training.dto.request.PlanMonthStatusRequest;
import com.company.pm.training.dto.request.PlanSaveRequest;
import com.company.pm.training.dto.vo.ImportResultVo;
import com.company.pm.training.dto.vo.PlanMatrixVo;
import com.company.pm.training.dto.vo.PlanVo;
import com.company.pm.training.service.TrnImportService;
import com.company.pm.training.service.TrnMatrixService;
import com.company.pm.training.service.TrnPlanService;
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

import java.util.Map;

/**
 * 年度培训计划：CRUD、发布归档、关闭/撤回、导入导出。
 */
@RestController("trnPlanController")
@RequestMapping("/api/training/plans")
public class PlanController {

    private final TrnPlanService planService;
    private final TrnImportService importService;
    private final TrnMatrixService matrixService;

    public PlanController(TrnPlanService planService, TrnImportService importService,
                          TrnMatrixService matrixService) {
        this.planService = planService;
        this.importService = importService;
        this.matrixService = matrixService;
    }

    @GetMapping
    @RequirePermission(module = TrnConstants.MODULE, action = "view")
    public R<PageResult<PlanVo>> page(PlanQuery query) {
        return R.ok(planService.page(query));
    }

    /**
     * 年度矩阵：主题 × 12 月。格子里是周期徽章，颜色由状态决定。
     * 注意路径要排在 /{id} 之前，否则 matrix 会被当成 id 解析。
     */
    @GetMapping("/matrix")
    @RequirePermission(module = TrnConstants.MODULE, action = "view")
    public R<PlanMatrixVo> matrix(@RequestParam(required = false) Integer year,
                                  @RequestParam(required = false) String keyword) {
        return R.ok(matrixService.matrix(year, keyword));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = TrnConstants.MODULE, action = "view")
    public R<PlanVo> get(@PathVariable Long id) {
        return R.ok(planService.get(id));
    }

    /**
     * 点格改状态（完成 / 待开始 / 逾期）；status 传空表示恢复按实施记录自动推导。
     */
    @PutMapping("/{id}/month-status")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "update_month_status", target = "trn_plan_status")
    public R<Map<String, Object>> updateMonthStatus(@PathVariable Long id,
                                                    @Valid @RequestBody PlanMonthStatusRequest req) {
        return R.ok(matrixService.updateMonthStatus(id, req));
    }

    /**
     * 把某个月从计划的培训月份里摘掉（矩阵里「取消该月」）。至少保留一个月。
     */
    @DeleteMapping("/{id}/months/{month}")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "remove_month", target = "trn_plan")
    public R<Void> removeMonth(@PathVariable Long id, @PathVariable Integer month) {
        matrixService.removeMonth(id, month);
        return R.ok();
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "create", target = "trn_plan")
    public R<Long> create(@Valid @RequestBody PlanSaveRequest req) {
        req.setId(null);
        return R.ok(planService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "update", target = "trn_plan")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody PlanSaveRequest req) {
        planService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "delete", target = "trn_plan")
    public R<Void> delete(@PathVariable Long id) {
        planService.delete(id);
        return R.ok();
    }

    /** 发布：置「已发布」并归档当年计划 */
    @PostMapping("/{id}/publish")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "publish", target = "trn_plan")
    public R<Map<String, Object>> publish(@PathVariable Long id) {
        return R.ok(planService.publish(id));
    }

    @PostMapping("/{id}/close")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "close", target = "trn_plan")
    public R<Void> close(@PathVariable Long id) {
        planService.close(id);
        return R.ok();
    }

    @PostMapping("/{id}/unpublish")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "manage")
    @AuditLog(module = TrnConstants.MODULE, action = "unpublish", target = "trn_plan")
    public R<Void> unpublish(@PathVariable Long id) {
        planService.unpublish(id);
        return R.ok();
    }

    @GetMapping("/export")
    @RequirePermission(module = TrnConstants.MODULE, action = "export")
    @AuditLog(module = TrnConstants.MODULE, action = "export", target = "trn_plan")
    public void export(PlanQuery query, HttpServletResponse response) {
        planService.export(query, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = TrnConstants.MODULE, action = "import")
    @AuditLog(module = TrnConstants.MODULE, action = "download_template", target = "trn_plan")
    public void template(HttpServletResponse response) {
        planService.template(response);
    }

    /**
     * 导入：一次上传直接落库，返回部分成功明细。
     *
     * @param overwrite true 时覆盖同年度同名计划，false 时跳过
     */
    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = TrnConstants.MODULE, action = "import")
    @AuditLog(module = TrnConstants.MODULE, action = "import", target = "trn_plan")
    public R<ImportResultVo> importPlans(@RequestParam("file") MultipartFile file,
                                         @RequestParam(required = false) Integer year,
                                         @RequestParam(required = false, defaultValue = "false") boolean overwrite) {
        return R.ok(importService.importPlans(file, year, overwrite));
    }
}
