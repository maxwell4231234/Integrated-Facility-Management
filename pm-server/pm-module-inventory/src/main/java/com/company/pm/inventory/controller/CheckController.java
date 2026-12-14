package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.CheckQuery;
import com.company.pm.inventory.dto.request.CheckCreateRequest;
import com.company.pm.inventory.dto.request.CheckItemUpdateRequest;
import com.company.pm.inventory.dto.vo.CheckVo;
import com.company.pm.inventory.service.InvCheckService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 盘点单 */
@RestController("invCheckController")
@RequestMapping("/api/inventory/checks")
public class CheckController {

    private final InvCheckService checkService;

    public CheckController(InvCheckService checkService) {
        this.checkService = checkService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_CHECKS, action = "view")
    public R<PageResult<CheckVo>> page(CheckQuery q) {
        return R.ok(checkService.page(q));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_CHECKS, action = "view")
    public R<CheckVo> get(@PathVariable Long id) {
        return R.ok(checkService.get(id));
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_CHECKS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_check")
    public R<Long> create(@RequestBody CheckCreateRequest req) {
        return R.ok(checkService.create(req));
    }

    @PutMapping("/{id}/items")
    @RequirePermission(module = InvConstants.SUB_CHECKS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update_items", target = "inv_check_item")
    public R<Void> updateItems(@PathVariable Long id, @RequestBody CheckItemUpdateRequest req) {
        checkService.updateItems(id, req);
        return R.ok();
    }

    @PostMapping("/{id}/submit")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_CHECKS, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "submit", target = "inv_check")
    public R<Void> submit(@PathVariable Long id) {
        checkService.submit(id);
        return R.ok();
    }
}
