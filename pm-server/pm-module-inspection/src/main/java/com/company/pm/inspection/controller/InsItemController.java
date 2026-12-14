package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsItemQuery;
import com.company.pm.inspection.dto.request.InsItemSaveRequest;
import com.company.pm.inspection.dto.vo.InsItemVo;
import com.company.pm.inspection.service.InsItemService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 点检项目库 */
@RestController("insItemController")
@RequestMapping("/api/inspection/items")
public class InsItemController {

    private final InsItemService itemService;

    public InsItemController(InsItemService itemService) {
        this.itemService = itemService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "view")
    public R<PageResult<InsItemVo>> page(InsItemQuery q) {
        return R.ok(itemService.page(q));
    }

    @GetMapping("/options")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "view")
    public R<List<InsItemVo>> options(@RequestParam(required = false) String itemType) {
        return R.ok(itemService.options(itemType));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "view")
    public R<InsItemVo> detail(@PathVariable Long id) {
        return R.ok(itemService.detail(id));
    }

    @PostMapping
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_item")
    public R<Long> create(@RequestBody @Valid InsItemSaveRequest req) {
        return R.ok(itemService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_item")
    public R<Void> update(@PathVariable Long id, @RequestBody @Valid InsItemSaveRequest req) {
        itemService.update(id, req);
        return R.ok();
    }

    /** 停用：返回仍引用它的已发布版本条数，前端提示「历史模板不受影响」 */
    @PutMapping("/{id}/disable")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_item")
    public R<Integer> disable(@PathVariable Long id) {
        return R.ok(itemService.disable(id));
    }

    @PutMapping("/{id}/enable")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_item")
    public R<Void> enable(@PathVariable Long id) {
        itemService.enable(id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_ITEMS, action = "delete")
    @AuditLog(module = InsConstants.MODULE, action = "delete", target = "ins_item")
    public R<Void> delete(@PathVariable Long id) {
        itemService.delete(id);
        return R.ok();
    }
}
