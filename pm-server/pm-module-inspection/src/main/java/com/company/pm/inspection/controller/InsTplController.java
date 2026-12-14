package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsTplQuery;
import com.company.pm.inspection.dto.request.InsTplItemSaveRequest;
import com.company.pm.inspection.dto.request.InsTplPublishRequest;
import com.company.pm.inspection.dto.request.InsTplSaveRequest;
import com.company.pm.inspection.dto.vo.InsTplItemVo;
import com.company.pm.inspection.dto.vo.InsTplVerVo;
import com.company.pm.inspection.dto.vo.InsTplVo;
import com.company.pm.inspection.service.InsTplService;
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

/**
 * 点检模板与版本。
 * 路径分两段：模板壳在 /templates 下，版本内容在 /templates/versions/{verId} 下，
 * 这样「已发布只读」的校验集中在 Service 一处，控制器只做转发。
 */
@RestController("insTplController")
@RequestMapping("/api/inspection/templates")
public class InsTplController {

    private final InsTplService tplService;

    public InsTplController(InsTplService tplService) {
        this.tplService = tplService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "view")
    public R<PageResult<InsTplVo>> page(InsTplQuery q) {
        return R.ok(tplService.page(q));
    }

    @GetMapping("/options")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "view")
    public R<List<InsTplVo>> options() {
        return R.ok(tplService.options());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "view")
    public R<InsTplVo> detail(@PathVariable Long id) {
        return R.ok(tplService.detail(id));
    }

    @PostMapping
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_tpl")
    public R<Long> create(@RequestBody @Valid InsTplSaveRequest req) {
        return R.ok(tplService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_tpl")
    public R<Void> update(@PathVariable Long id, @RequestBody @Valid InsTplSaveRequest req) {
        tplService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "delete")
    @AuditLog(module = InsConstants.MODULE, action = "delete", target = "ins_tpl")
    public R<Void> delete(@PathVariable Long id) {
        tplService.delete(id);
        return R.ok();
    }

    // ---------------------------------------------------------------- 版本

    @GetMapping("/{tplId}/versions")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "view")
    public R<List<InsTplVerVo>> versions(@PathVariable Long tplId) {
        return R.ok(tplService.versions(tplId));
    }

    /** 另存新版本：复制最新版本的全部快照，状态草稿 */
    @PostMapping("/{tplId}/versions")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_tpl_ver")
    public R<Long> createVersion(@PathVariable Long tplId) {
        return R.ok(tplService.createVersion(tplId));
    }

    @GetMapping("/versions/{verId}/items")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "view")
    public R<List<InsTplItemVo>> items(@PathVariable Long verId) {
        return R.ok(tplService.items(verId));
    }

    @PutMapping("/versions/{verId}/items")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "update", target = "ins_tpl_item")
    public R<Void> saveItems(@PathVariable Long verId,
                             @RequestBody List<InsTplItemSaveRequest> items) {
        tplService.saveItems(verId, items);
        return R.ok();
    }

    @PostMapping("/versions/{verId}/publish")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "publish", target = "ins_tpl_ver")
    public R<Void> publish(@PathVariable Long verId, @RequestBody @Valid InsTplPublishRequest req) {
        tplService.publish(verId, req);
        return R.ok();
    }

    @PostMapping("/versions/{verId}/archive")
    @RequirePermission(module = InsConstants.SUB_TEMPLATES, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "archive", target = "ins_tpl_ver")
    public R<Void> archive(@PathVariable Long verId) {
        tplService.archive(verId);
        return R.ok();
    }
}
