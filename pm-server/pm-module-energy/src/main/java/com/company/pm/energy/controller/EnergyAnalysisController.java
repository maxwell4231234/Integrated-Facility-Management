package com.company.pm.energy.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.vo.EnergyAnalysisVo;
import com.company.pm.energy.service.EnergyAnalysisService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 能源分析：看板聚合（KPI/分类型汇总/12 月序列/环比同比/达成率）+ 年度汇总导出 */
@RestController("energyAnalysisController")
@RequestMapping("/api/energy/analysis")
public class EnergyAnalysisController {

    private final EnergyAnalysisService analysisService;

    public EnergyAnalysisController(EnergyAnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @GetMapping
    @RequirePermission(module = EnmConstants.SUB_ANALYSIS, action = "view")
    public R<EnergyAnalysisVo> analyze(@RequestParam(required = false) Integer year,
                                       @RequestParam(required = false) Integer month,
                                       @RequestParam(required = false) String energyType) {
        return R.ok(analysisService.analyze(year, month, energyType));
    }

    @GetMapping("/export")
    @RequirePermission(module = EnmConstants.SUB_ANALYSIS, action = "export")
    @AuditLog(module = EnmConstants.MODULE, action = "export", target = "enm_analysis")
    public void export(@RequestParam(required = false) Integer year, HttpServletResponse response) {
        analysisService.exportSummary(year, response);
    }
}
