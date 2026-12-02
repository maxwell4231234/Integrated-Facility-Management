package com.company.pm.doc.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.vo.DocDashboardVo;
import com.company.pm.doc.service.DocFileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 作业文件概览：台账总数、发布/待发布/作废、缺文件、近 30 天发布、按类别分布。
 */
@RestController("docDashboardController")
@RequestMapping("/api/doc/dashboard")
public class DashboardController {

    private final DocFileService docService;

    public DashboardController(DocFileService docService) {
        this.docService = docService;
    }

    @GetMapping
    @RequirePermission(module = DocConstants.MODULE, action = "view")
    public R<DocDashboardVo> dashboard() {
        return R.ok(docService.dashboard());
    }
}
