package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.RuleTestRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchRestRule;
import com.company.pm.schedule.service.SchConfigService;
import com.company.pm.schedule.service.SchRuleService;
import com.company.pm.schedule.service.SchRuleTestService;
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
import java.util.Map;

@RestController("schRuleController")
@RequestMapping("/api/schedule/rules")
public class RuleController {

    private final SchRuleService ruleService;
    private final SchRuleTestService testService;
    private final SchConfigService configService;

    public RuleController(SchRuleService ruleService, SchRuleTestService testService,
                          SchConfigService configService) {
        this.ruleService = ruleService;
        this.testService = testService;
        this.configService = configService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_RULES, action = "view")
    public R<List<SchVos.RuleVo>> list(@RequestParam(required = false) String scope) {
        return R.ok(ruleService.list(scope));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_RULES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_rest_rule")
    public R<Long> create(@RequestBody SchRestRule req) {
        req.setId(null);
        return R.ok(ruleService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_RULES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_rest_rule")
    public R<Void> update(@PathVariable Long id, @RequestBody SchRestRule req) {
        ruleService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_RULES, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_rest_rule")
    public R<Void> delete(@PathVariable Long id) {
        ruleService.delete(id);
        return R.ok();
    }

    @PostMapping("/test")
    @RequirePermission(module = SchConstants.SUB_RULES, action = "view")
    public R<SchVos.RuleTestResultVo> test(@RequestBody RuleTestRequest req) {
        return R.ok(testService.test(req));
    }

    @GetMapping("/weights")
    @RequirePermission(module = SchConstants.SUB_RULES, action = "view")
    public R<Map<String, Object>> weights() {
        return R.ok(configService.weights());
    }

    @PutMapping("/weights")
    @RequirePermission(module = SchConstants.SUB_RULES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_config")
    public R<Void> saveWeights(@RequestBody Map<String, Object> body) {
        configService.saveWeights(body);
        return R.ok();
    }
}
