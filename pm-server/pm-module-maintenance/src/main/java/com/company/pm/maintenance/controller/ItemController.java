package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.common.security.UserContext;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.query.ItemQuery;
import com.company.pm.maintenance.dto.request.ImportCommitRequest;
import com.company.pm.maintenance.dto.request.ItemSaveRequest;
import com.company.pm.maintenance.dto.vo.ImportPreviewVo;
import com.company.pm.maintenance.dto.vo.ItemVo;
import com.company.pm.maintenance.dto.vo.SchedulePreviewVo;
import com.company.pm.maintenance.service.MntImportService;
import com.company.pm.maintenance.service.MntItemService;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 项目库 + Excel 导入向导。
 */
@RestController
@RequestMapping("/api/maintenance/items")
public class ItemController {

    private final MntItemService itemService;
    private final MntImportService importService;

    public ItemController(MntItemService itemService, MntImportService importService) {
        this.itemService = itemService;
        this.importService = importService;
    }

    @GetMapping
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "view")
    public R<PageResult<ItemVo>> page(ItemQuery query) {
        return R.ok(itemService.page(query));
    }

    /** 下拉：报告/作业填条目时取项目库，算 maintenance 的只读能力 */
    @GetMapping("/options")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "view")
    public R<List<Map<String, Object>>> options() {
        return R.ok(itemService.options());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "view")
    public R<ItemVo> get(@PathVariable Long id, @RequestParam(required = false) Integer year) {
        return R.ok(itemService.get(id, year));
    }

    @PostMapping
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "create", target = "mnt_item")
    public R<Long> create(@Valid @RequestBody ItemSaveRequest req) {
        req.setId(null);
        return R.ok(itemService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "update", target = "mnt_item")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ItemSaveRequest req) {
        itemService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "delete")
    @AuditLog(module = MntConstants.MODULE, action = "delete", target = "mnt_item")
    public R<Void> delete(@PathVariable Long id) {
        itemService.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/toggle")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "toggle", target = "mnt_item")
    public R<Map<String, Object>> toggle(@PathVariable Long id) {
        return R.ok(Map.of("active", itemService.toggle(id)));
    }

    /** 排程预览：改周期/起始月/基准日时先算给用户看，不落库 */
    @GetMapping("/schedule-preview")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "view")
    public R<SchedulePreviewVo> preview(@RequestParam(required = false) Integer year,
                                        @RequestParam(required = false) String cycle,
                                        @RequestParam(required = false) Integer startMonth,
                                        @RequestParam(required = false) Integer anchorDay) {
        return R.ok(itemService.preview(year, cycle, startMonth, anchorDay));
    }

    @GetMapping("/export")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "export")
    @AuditLog(module = MntConstants.MODULE, action = "export", target = "mnt_item")
    public void export(ItemQuery query, HttpServletResponse response) {
        itemService.export(query, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "import")
    @AuditLog(module = MntConstants.MODULE, action = "download_template", target = "mnt_item")
    public void template(HttpServletResponse response) {
        itemService.template(response);
    }

    /** 导入第一步：解析 + 冲突识别，返回预览，不写库 */
    @PostMapping("/import/preview")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "import")
    @AuditLog(module = MntConstants.MODULE, action = "import_preview", target = "mnt_item")
    public R<ImportPreviewVo> importPreview(@RequestParam("file") MultipartFile file,
                                           @RequestParam(required = false) Integer year) {
        return R.ok(importService.preview(file, year, UserContext.userId()));
    }

    /** 导入第二步：确认提交 */
    @PostMapping("/import/commit")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_ITEMS, action = "import")
    @AuditLog(module = MntConstants.MODULE, action = "import", target = "mnt_item")
    public R<Map<String, Object>> importCommit(@Valid @RequestBody ImportCommitRequest req) {
        return R.ok(importService.commit(req, UserContext.userId()));
    }
}
