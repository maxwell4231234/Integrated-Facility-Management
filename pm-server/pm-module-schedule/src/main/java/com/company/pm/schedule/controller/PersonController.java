package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.PersonSaveRequest;
import com.company.pm.schedule.dto.vo.ImportResultVo;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchImportService;
import com.company.pm.schedule.service.SchPersonService;
import jakarta.servlet.http.HttpServletResponse;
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

@RestController("schPersonController")
@RequestMapping("/api/schedule/persons")
public class PersonController {

    private final SchPersonService service;
    private final SchImportService importService;

    public PersonController(SchPersonService service, SchImportService importService) {
        this.service = service;
        this.importService = importService;
    }

    @GetMapping("/template")
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "import")
    @AuditLog(module = SchConstants.MODULE, action = "download_template", target = "sch_person")
    public void template(HttpServletResponse response) {
        importService.personTemplate(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "import")
    @AuditLog(module = SchConstants.MODULE, action = "import", target = "sch_person")
    public R<ImportResultVo> importPersons(@RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "false") boolean overwrite) {
        return R.ok(importService.importPersons(file, overwrite));
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "view")
    public R<List<SchVos.PersonVo>> list(@RequestParam(required = false) Long teamId,
                                         @RequestParam(required = false) Long positionId,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) Integer active) {
        return R.ok(service.list(teamId, positionId, status, keyword, active));
    }

    @GetMapping("/user-options")
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "view")
    public R<List<Map<String, Object>>> userOptions() {
        return R.ok(service.userOptions());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "view")
    public R<SchVos.PersonVo> detail(@PathVariable Long id) {
        return R.ok(service.getVo(id));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_person")
    public R<Long> create(@RequestBody PersonSaveRequest req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_person")
    public R<Void> update(@PathVariable Long id, @RequestBody PersonSaveRequest req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_PERSONS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_person")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
