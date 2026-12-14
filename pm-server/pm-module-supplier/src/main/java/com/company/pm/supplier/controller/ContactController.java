package com.company.pm.supplier.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.ContactSaveRequest;
import com.company.pm.supplier.dto.vo.ContactVo;
import com.company.pm.supplier.service.SupContactService;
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

/** 联系人：CRUD + 主联系人切换 */
@RestController("supContactController")
@RequestMapping("/api/supplier/contacts")
public class ContactController {

    private final SupContactService contactService;

    public ContactController(SupContactService contactService) {
        this.contactService = contactService;
    }

    @GetMapping
    @RequirePermission(module = SupConstants.SUB_CONTACTS, action = "view")
    public R<List<ContactVo>> list(@RequestParam Long supplierId) {
        return R.ok(contactService.listBySupplier(supplierId));
    }

    @PostMapping
    @RequirePermission(module = SupConstants.SUB_CONTACTS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "create", target = "sup_contact")
    public R<Long> create(@RequestParam Long supplierId, @RequestBody ContactSaveRequest req) {
        return R.ok(contactService.create(supplierId, req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_CONTACTS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "update", target = "sup_contact")
    public R<Void> update(@PathVariable Long id, @RequestBody ContactSaveRequest req) {
        contactService.update(id, req);
        return R.ok();
    }

    /** 设为主联系人：自动把原主联系人降级，不需要先取消 */
    @PutMapping("/{id}/primary")
    @RequirePermission(module = SupConstants.SUB_CONTACTS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "update", target = "sup_contact")
    public R<Void> setPrimary(@PathVariable Long id) {
        contactService.setPrimary(id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_CONTACTS, action = "delete")
    @AuditLog(module = SupConstants.MODULE, action = "delete", target = "sup_contact")
    public R<Void> delete(@PathVariable Long id) {
        contactService.delete(id);
        return R.ok();
    }
}
