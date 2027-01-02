package com.company.pm.energy.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.request.MonthSaveRequest;
import com.company.pm.energy.dto.vo.ImportResultVo;
import com.company.pm.energy.dto.vo.MonthDetailVo;
import com.company.pm.energy.dto.vo.RecordYearVo;
import com.company.pm.energy.service.EnergyRecordService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 月度能耗：年度列表、某月回显、整月录入/保存、清空当月（管理密码）、导出、模板下载与 Excel 导入。
 * 权限模块：energy.records（import 默认只给管理员，可在角色权限里按需授予）。
 */
@RestController("energyRecordController")
@RequestMapping("/api/energy/records")
public class EnergyRecordController {

    private final EnergyRecordService recordService;

    public EnergyRecordController(EnergyRecordService recordService) {
        this.recordService = recordService;
    }

    @GetMapping
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "view")
    public R<RecordYearVo> yearRecords(@RequestParam(required = false) Integer year) {
        return R.ok(recordService.yearRecords(year));
    }

    @GetMapping("/month")
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "view")
    public R<MonthDetailVo> monthDetail(@RequestParam(required = false) Integer year,
                                        @RequestParam(required = false) Integer month) {
        return R.ok(recordService.monthDetail(year, month));
    }

    @PostMapping("/month")
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "write")
    @AuditLog(module = EnmConstants.MODULE, action = "record_save", target = "enm_record")
    public R<MonthDetailVo> saveMonth(@Valid @RequestBody MonthSaveRequest req) {
        return R.ok(recordService.saveMonth(req));
    }

    @DeleteMapping("/month")
    @RequireManagePassword
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "delete")
    @AuditLog(module = EnmConstants.MODULE, action = "record_delete", target = "enm_record")
    public R<Void> clearMonth(@RequestParam Integer year, @RequestParam Integer month) {
        recordService.clearMonth(year, month);
        return R.ok();
    }

    @GetMapping("/export")
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "export")
    @AuditLog(module = EnmConstants.MODULE, action = "export", target = "enm_record")
    public void export(@RequestParam(required = false) Integer year, HttpServletResponse response) {
        recordService.exportRecords(year, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "import")
    @AuditLog(module = EnmConstants.MODULE, action = "download_template", target = "enm_record")
    public void template(HttpServletResponse response) {
        recordService.template(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = EnmConstants.SUB_RECORDS, action = "import")
    @AuditLog(module = EnmConstants.MODULE, action = "import", target = "enm_record")
    public R<ImportResultVo> importRecords(@RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "false") boolean overwrite) {
        return R.ok(recordService.importRows(file, overwrite));
    }
}
