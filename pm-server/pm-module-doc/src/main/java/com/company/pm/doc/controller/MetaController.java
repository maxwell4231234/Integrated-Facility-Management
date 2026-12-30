package com.company.pm.doc.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.config.AppProperties;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.vo.DocFileVo;
import com.company.pm.doc.service.DocCategoryService;
import com.company.pm.doc.service.DocFileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文件管理字典 + 维保联动匹配接口。
 * 前端中文一律从这里取，不在页面里硬编码；类别来自 doc_category 表（可自定义，仅启用）。
 */
@RestController("docMetaController")
@RequestMapping("/api/doc")
public class MetaController {

    private final DocFileService docService;
    private final DocCategoryService categoryService;
    private final AppProperties appProperties;

    public MetaController(DocFileService docService, DocCategoryService categoryService,
                          AppProperties appProperties) {
        this.docService = docService;
        this.categoryService = categoryService;
        this.appProperties = appProperties;
    }

    @GetMapping("/meta")
    @RequirePermission(module = DocConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> ret = new LinkedHashMap<>();
        List<Map<String, Object>> categories = categoryService.options();
        ret.put("categories", categories);
        ret.put("statuses", options(DocConstants.STATUS_LABELS));

        Map<String, Object> defaults = new LinkedHashMap<>();
        // 默认类别 = 排序第一的启用类别（没有启用类别时留空，由用户去类别管理里建）
        defaults.put("category", categories.isEmpty() ? "" : categories.get(0).get("value"));
        defaults.put("status", DocConstants.ST_DRAFT);
        ret.put("defaults", defaults);

        ret.put("fileNoRule", "留空自动生成（ZY-年-三位序号）");
        ret.put("archiveLabel", DocConstants.ARCHIVE_LABEL);
        ret.put("accept", DocConstants.UPLOAD_ACCEPT);
        ret.put("maxUploadMb", appProperties.getUploadMaxMb());
        ret.put("maxFolderDepth", DocConstants.MAX_FOLDER_DEPTH);
        ret.put("previewHint", "PDF / 图片直接预览，Office 自动转 PDF；转换失败请下载查看");
        return R.ok(ret);
    }

    /**
     * 与维保作业匹配（预留）：按类别 + 岗位取已发布文件。
     * 维保侧点作业时带上 category/post 即可跳转查看指导书，当前维保页面尚未接入。
     */
    @GetMapping("/match")
    @RequirePermission(module = DocConstants.MODULE, action = "view")
    public R<List<DocFileVo>> match(@RequestParam(required = false) String category,
                                    @RequestParam(required = false) String post,
                                    @RequestParam(required = false) Integer limit) {
        return R.ok(docService.match(category, post, limit));
    }

    private List<Map<String, Object>> options(Map<String, String> map) {
        List<Map<String, Object>> list = new ArrayList<>();
        map.forEach((k, v) -> list.add(Map.of("value", k, "label", v)));
        return list;
    }
}
