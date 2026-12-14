package com.company.pm.supplier.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.vo.QualificationVo;
import com.company.pm.supplier.service.SupQualificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 供应商侧预警聚合。单独一个 Controller 是为了保持路径 /api/supplier/expiring-qualifications，
 * 不塞进 qualifications 前缀下。概览页（S7）会复用这个接口。
 */
@RestController("supAlertController")
@RequestMapping("/api/supplier")
public class SupplierAlertController {

    private final SupQualificationService qualService;

    public SupplierAlertController(SupQualificationService qualService) {
        this.qualService = qualService;
    }

    /** 已过期 + days 天内到期的证照，带供应商编码与名称 */
    @GetMapping("/expiring-qualifications")
    @RequirePermission(module = SupConstants.SUB_ALERTS, action = "view")
    public R<List<QualificationVo>> expiring(@RequestParam(defaultValue = "30") int days) {
        return R.ok(qualService.expiring(days));
    }
}
