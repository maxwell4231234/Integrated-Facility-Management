package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.security.UserContext;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.NoticeSendRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchNoticeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schNoticeController")
@RequestMapping("/api/schedule/notices")
public class NoticeController {

    private final SchNoticeService service;

    public NoticeController(SchNoticeService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_NOTICES, action = "view")
    public R<List<SchVos.NoticeVo>> list(@RequestParam(required = false) String receiverType,
                                         @RequestParam(required = false) Long receiverId,
                                         @RequestParam(required = false) String kind,
                                         @RequestParam(required = false) Integer readFlag) {
        return R.ok(service.list(receiverType, receiverId, kind, readFlag));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_NOTICES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "send", target = "sch_notice")
    public R<Integer> send(@RequestBody NoticeSendRequest req) {
        return R.ok(service.sendBatch(req));
    }

    @PostMapping("/{id}/read")
    @RequirePermission(module = SchConstants.SUB_NOTICES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "read", target = "sch_notice")
    public R<Void> read(@PathVariable Long id) {
        service.markRead(id);
        return R.ok();
    }

    @PostMapping("/read-all")
    @RequirePermission(module = SchConstants.SUB_NOTICES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "read-all", target = "sch_notice")
    public R<Integer> readAll(@RequestParam(required = false) String receiverType,
                              @RequestParam(required = false) Long receiverId) {
        if (receiverType != null && receiverId != null) {
            return R.ok(service.markAllRead(receiverType, receiverId));
        }
        return R.ok(service.markAllMineRead(UserContext.userId()));
    }
}
