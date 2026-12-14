package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.CompareVo;
import com.company.pm.schedule.dto.vo.VersionVo;
import com.company.pm.schedule.service.SchVersionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 排班版本：历史快照、两版对比、回滚。
 * 回滚不删历史，而是在覆盖当月明细后再记一个 ROLLBACK 版本，链路始终完整。
 */
@RestController("schVersionController")
@RequestMapping("/api/schedule/versions")
public class VersionController {

    private final SchVersionService versionService;

    public VersionController(SchVersionService versionService) {
        this.versionService = versionService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_VERSIONS, action = "view")
    public R<List<VersionVo>> list(@RequestParam Integer year, @RequestParam Integer month) {
        return R.ok(versionService.list(year, month));
    }

    @GetMapping("/compare")
    @RequirePermission(module = SchConstants.SUB_VERSIONS, action = "view")
    public R<CompareVo> compare(@RequestParam Long leftId, @RequestParam Long rightId) {
        return R.ok(versionService.compare(leftId, rightId));
    }

    @PostMapping("/{id}/rollback")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_VERSIONS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "rollback", target = "sch_version")
    public R<Map<String, Object>> rollback(@PathVariable Long id) {
        return R.ok(versionService.rollback(id));
    }
}
