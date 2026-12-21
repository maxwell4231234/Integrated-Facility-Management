package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.CellSaveRequest;
import com.company.pm.schedule.dto.request.LockRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchPlanService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController("schBoardController")
@RequestMapping("/api/schedule/board")
public class BoardController {

    private final SchPlanService service;

    public BoardController(SchPlanService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_SCHEDULES, action = "view")
    public R<SchVos.BoardVo> board(@RequestParam(required = false) Long planId,
                                   @RequestParam(required = false) Integer year,
                                   @RequestParam(required = false) Integer month,
                                   @RequestParam(required = false) Long teamId,
                                   @RequestParam(required = false) Long positionId,
                                   @RequestParam(required = false) Long personId,
                                   @RequestParam(required = false) String status) {
        return R.ok(service.board(planId, year, month, teamId, positionId, personId, status));
    }

    @PutMapping("/cell")
    @RequirePermission(module = SchConstants.SUB_SCHEDULES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "adjust", target = "sch_assignment")
    public R<Map<String, Object>> saveCell(@RequestBody CellSaveRequest req) {
        return R.ok(service.saveCell(req));
    }

    @PostMapping("/lock")
    @RequirePermission(module = SchConstants.SUB_SCHEDULES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "lock", target = "sch_assignment")
    public R<Integer> lock(@RequestBody LockRequest req) {
        return R.ok(service.lock(req));
    }

    @GetMapping("/export")
    @RequirePermission(module = SchConstants.SUB_SCHEDULES, action = "export")
    public void export(@RequestParam Long planId, HttpServletResponse response) {
        service.export(planId, response);
    }
}
