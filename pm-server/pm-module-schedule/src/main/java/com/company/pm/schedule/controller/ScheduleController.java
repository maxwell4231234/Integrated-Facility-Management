package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.CellSaveRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.request.SubstituteRequest;
import com.company.pm.schedule.dto.vo.MatrixVo;
import com.company.pm.schedule.service.SchScheduleService;
import com.company.pm.schedule.service.SchVersionService;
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

import java.util.Map;

/**
 * 月度排班：排班表矩阵、自动生成、手工换班、确认发布、导出。
 */
@RestController("schScheduleController")
@RequestMapping("/api/schedule/schedules")
public class ScheduleController {

    private final SchScheduleService scheduleService;
    private final SchVersionService versionService;

    public ScheduleController(SchScheduleService scheduleService, SchVersionService versionService) {
        this.scheduleService = scheduleService;
        this.versionService = versionService;
    }

    /** 月度排班表：人员行 × 日期列 + 缺人明细 + 统计 */
    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<MatrixVo> matrix(@RequestParam(required = false) Integer year,
                              @RequestParam(required = false) Integer month) {
        return R.ok(scheduleService.matrix(year, month));
    }

    /** 自动排班：已有数据必须显式 overwrite 才覆盖 */
    @PostMapping("/generate")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "generate", target = "sch_schedule")
    public R<Map<String, Object>> generate(@RequestBody GenerateRequest req) {
        return R.ok(scheduleService.generate(req));
    }

    /** 换班 / 置休：shiftId 传空即置休 */
    @PutMapping("/cell")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_schedule")
    public R<Map<String, Object>> saveCell(@Valid @RequestBody CellSaveRequest req) {
        return R.ok(scheduleService.saveCell(req));
    }

    /** 替岗：请假/缺人的当天，指定另一个人顶这个班 */
    @PostMapping("/substitute")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "substitute", target = "sch_schedule")
    public R<Map<String, Object>> substitute(@Valid @RequestBody SubstituteRequest req) {
        return R.ok(scheduleService.substitute(req));
    }

    /** 确认当月排班：拍一条 CONFIRM 版本快照 */
    @PostMapping("/confirm")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "confirm", target = "sch_schedule")
    public R<Map<String, Object>> confirm(@RequestParam Integer year, @RequestParam Integer month) {
        return R.ok(versionService.confirm(year, month));
    }

    /** 清空当月排班：整月格全删，但会先拍一个版本，随时能回滚回来 */
    @DeleteMapping
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "reset", target = "sch_schedule")
    public R<Map<String, Object>> reset(@RequestParam(required = false) Integer year,
                                        @RequestParam(required = false) Integer month) {
        return R.ok(scheduleService.resetMonth(year, month));
    }

    @GetMapping("/export")
    @RequirePermission(module = SchConstants.MODULE, action = "export")
    @AuditLog(module = SchConstants.MODULE, action = "export", target = "sch_schedule")
    public void export(@RequestParam(required = false) Integer year,
                       @RequestParam(required = false) Integer month,
                       HttpServletResponse response) {
        scheduleService.export(year, month, response);
    }
}
