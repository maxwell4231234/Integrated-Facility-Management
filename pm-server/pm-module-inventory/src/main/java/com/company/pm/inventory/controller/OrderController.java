package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.OrderQuery;
import com.company.pm.inventory.dto.request.OrderSaveRequest;
import com.company.pm.inventory.dto.vo.OrderVo;
import com.company.pm.inventory.service.InvOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 出入库单 */
@RestController("invOrderController")
@RequestMapping("/api/inventory/orders")
public class OrderController {

    private final InvOrderService orderService;

    public OrderController(InvOrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "view")
    public R<PageResult<OrderVo>> page(OrderQuery q) {
        return R.ok(orderService.page(q));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "view")
    public R<OrderVo> get(@PathVariable Long id) {
        return R.ok(orderService.get(id));
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_order")
    public R<Long> create(@RequestBody OrderSaveRequest req) {
        return R.ok(orderService.create(req));
    }

    @PostMapping("/{id}/confirm")
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "confirm", target = "inv_order")
    public R<Void> confirm(@PathVariable Long id) {
        orderService.confirm(id);
        return R.ok();
    }

    @PostMapping("/{id}/reverse")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "reverse", target = "inv_order")
    public R<Long> reverse(@PathVariable Long id) {
        return R.ok(orderService.reverse(id));
    }

    @PostMapping("/{id}/void")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_ORDERS, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "void", target = "inv_order")
    public R<Void> void_(@PathVariable Long id) {
        orderService.void_(id);
        return R.ok();
    }
}
