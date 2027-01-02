package com.company.pm.energy.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.request.BudgetFillRequest;
import com.company.pm.energy.dto.request.BudgetSaveRequest;
import com.company.pm.energy.dto.vo.BudgetFillVo;
import com.company.pm.energy.dto.vo.BudgetMatrixVo;
import com.company.pm.energy.service.EnergyBudgetService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 能源预算：4×12 矩阵查询、整年批量保存、复制上年/按年总额均摊（预填）、清空本年（管理密码）、导出 */
@RestController("energyBudgetController")
@RequestMapping("/api/energy/budgets")
public class EnergyBudgetController {

    private final EnergyBudgetService budgetService;

    public EnergyBudgetController(EnergyBudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @GetMapping
    @RequirePermission(module = EnmConstants.SUB_BUDGETS, action = "view")
    public R<BudgetMatrixVo> matrix(@RequestParam(required = false) Integer year) {
        return R.ok(budgetService.matrix(year));
    }

    @PutMapping
    @RequirePermission(module = EnmConstants.SUB_BUDGETS, action = "write")
    @AuditLog(module = EnmConstants.MODULE, action = "budget_save", target = "enm_budget")
    public R<BudgetMatrixVo> save(@Valid @RequestBody BudgetSaveRequest req) {
        return R.ok(budgetService.save(req));
    }

    /** 预填矩阵（不落库）：copyLastYear / spreadAnnual，由前端应用到矩阵后走保存 */
    @PostMapping("/fill")
    @RequirePermission(module = EnmConstants.SUB_BUDGETS, action = "write")
    public R<BudgetFillVo> fill(@Valid @RequestBody BudgetFillRequest req) {
        return R.ok(budgetService.fill(req));
    }

    @DeleteMapping
    @RequireManagePassword
    @RequirePermission(module = EnmConstants.SUB_BUDGETS, action = "delete")
    @AuditLog(module = EnmConstants.MODULE, action = "budget_clear", target = "enm_budget")
    public R<Void> clear(@RequestParam Integer year) {
        budgetService.clear(year);
        return R.ok();
    }

    @GetMapping("/export")
    @RequirePermission(module = EnmConstants.SUB_BUDGETS, action = "export")
    @AuditLog(module = EnmConstants.MODULE, action = "export", target = "enm_budget")
    public void export(@RequestParam(required = false) Integer year, HttpServletResponse response) {
        budgetService.export(year, response);
    }
}
