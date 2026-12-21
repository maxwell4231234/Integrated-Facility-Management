package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.service.SchTeamService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schTeamController")
@RequestMapping("/api/schedule/teams")
public class TeamController {

    private final SchTeamService service;

    public TeamController(SchTeamService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_TEAMS, action = "view")
    public R<List<SchVos.TeamVo>> list() {
        return R.ok(service.list());
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_TEAMS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_team")
    public R<Long> create(@RequestBody SchTeam req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_TEAMS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_team")
    public R<Void> update(@PathVariable Long id, @RequestBody SchTeam req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_TEAMS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_team")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
