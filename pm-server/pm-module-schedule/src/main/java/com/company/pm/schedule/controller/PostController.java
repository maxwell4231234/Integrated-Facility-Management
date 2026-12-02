package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.PostSaveRequest;
import com.company.pm.schedule.dto.vo.PostVo;
import com.company.pm.schedule.service.SchPostService;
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

/**
 * 排班岗位：岗位决定「需要几个人」，是自动排班的补人口径。
 */
@RestController("schPostController")
@RequestMapping("/api/schedule/posts")
public class PostController {

    private final SchPostService postService;

    public PostController(SchPostService postService) {
        this.postService = postService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<List<PostVo>> list(@RequestParam(required = false) Boolean schedulableOnly) {
        return R.ok(postService.list(schedulableOnly));
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_post")
    public R<Long> create(@Valid @RequestBody PostSaveRequest req) {
        req.setId(null);
        return R.ok(postService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_post")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody PostSaveRequest req) {
        postService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_post")
    public R<Void> delete(@PathVariable Long id) {
        postService.delete(id);
        return R.ok();
    }
}
