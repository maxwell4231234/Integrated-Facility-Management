package com.company.pm.system.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.api.R;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.dto.DeptSaveRequest;
import com.company.pm.system.dto.DeptVo;
import com.company.pm.system.service.DeptService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 部门管理。权限点复用 {@code system:user}——部门是用户与权限的一部分，
 * 再单开一个动作只会让角色矩阵多一列而没有任何业务区分度。
 */
@RestController
@RequestMapping("/api/system/depts")
public class DeptController {

    private final DeptService deptService;

    public DeptController(DeptService deptService) {
        this.deptService = deptService;
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_DEPTS, action = "user")
    public R<List<DeptVo>> tree() {
        return R.ok(deptService.tree());
    }

    /** 下拉选项（用户编辑页、业务表单指派用），扁平带层级缩进 */
    @PublicApi(reason = "部门下拉：指派/责任人等业务表单需要，只返回 id、名称与层级缩进")
    @GetMapping("/options")
    public R<List<Map<String, Object>>> options() {
        return R.ok(deptService.options());
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_DEPTS, action = "user")
    @AuditLog(module = "system", action = "create", target = "dept")
    public R<Long> create(@Valid @RequestBody DeptSaveRequest req) {
        req.setId(null);
        return R.ok(deptService.save(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_DEPTS, action = "user")
    @AuditLog(module = "system", action = "update", target = "dept")
    public R<Long> update(@PathVariable Long id, @Valid @RequestBody DeptSaveRequest req) {
        req.setId(id);
        return R.ok(deptService.save(req));
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SysConstants.SUB_DEPTS, action = "user")
    @AuditLog(module = "system", action = "delete", target = "dept")
    public R<Void> delete(@PathVariable Long id) {
        deptService.delete(id);
        return R.ok();
    }
}
