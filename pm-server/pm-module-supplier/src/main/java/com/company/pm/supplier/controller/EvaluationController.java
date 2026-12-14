package com.company.pm.supplier.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.EvalSaveRequest;
import com.company.pm.supplier.dto.vo.EvalVo;
import com.company.pm.supplier.service.SupEvaluationService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 履约评价：录入、列表、删除。没有修改接口——分数事后可改就失去评价的意义，
 * 要调整就删掉重录，历史留痕在审计日志里。
 */
@RestController("supEvaluationController")
@RequestMapping("/api/supplier/evaluations")
public class EvaluationController {

    private final SupEvaluationService evalService;

    public EvaluationController(SupEvaluationService evalService) {
        this.evalService = evalService;
    }

    @GetMapping
    @RequirePermission(module = SupConstants.SUB_EVALUATIONS, action = "view")
    public R<List<EvalVo>> list(@RequestParam Long supplierId) {
        return R.ok(evalService.listBySupplier(supplierId));
    }

    @PostMapping
    @RequirePermission(module = SupConstants.SUB_EVALUATIONS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "create", target = "sup_evaluation")
    public R<Long> create(@RequestBody EvalSaveRequest req) {
        return R.ok(evalService.create(req));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_EVALUATIONS, action = "delete")
    @AuditLog(module = SupConstants.MODULE, action = "delete", target = "sup_evaluation")
    public R<Void> delete(@PathVariable Long id) {
        evalService.delete(id);
        return R.ok();
    }
}
