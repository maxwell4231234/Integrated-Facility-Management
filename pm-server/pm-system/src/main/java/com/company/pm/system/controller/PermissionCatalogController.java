package com.company.pm.system.controller;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.api.R;
import com.company.pm.common.base.PermissionAction;
import com.company.pm.common.security.PermissionCatalog;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限目录（只读）。
 *
 * <p>前端有两处必须用它，否则一定会漂移：
 * <ul>
 *   <li>侧边菜单：模块/子模块的中文名与顺序只在这里维护，前端不再各写一份；</li>
 *   <li>角色编辑页的权限树：勾选项 = 目录，存回去的码也来自目录。</li>
 * </ul>
 *
 * <p>放在登录即可（不要求 system 权限）：任何登录用户都要靠它渲染菜单，
 * 但返回的只是「有哪些权限码、叫什么名字」，不含任何业务数据，也不含某个角色的授权明细。
 */
@RestController
@RequestMapping("/api/system/permissions")
public class PermissionCatalogController {

    @PublicApi(reason = "权限目录：前端渲染侧边菜单与角色权限树，只返回权限码与中文名，不含业务数据")
    @GetMapping("/catalog")
    public R<Map<String, Object>> catalog() {
        List<Map<String, Object>> modules = new ArrayList<>();
        for (PermissionCatalog.Module m : PermissionCatalog.modules()) {
            Map<String, Object> mo = new LinkedHashMap<>();
            mo.put("code", m.code());
            mo.put("label", m.label());
            List<Map<String, Object>> subs = new ArrayList<>();
            for (PermissionCatalog.Sub s : m.subs()) {
                Map<String, Object> so = new LinkedHashMap<>();
                so.put("code", s.fullCode(m.code()));
                so.put("label", s.label());
                so.put("actions", s.actions());
                subs.add(so);
            }
            mo.put("subs", subs);
            modules.add(mo);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modules", modules);
        // 动作中文名：前端权限树、操作日志都用这一份，避免前端自己翻译
        out.put("actionLabels", actionLabels());
        return R.ok(out);
    }

    private Map<String, String> actionLabels() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put(PermissionAction.VIEW, "查看");
        map.put(PermissionAction.WRITE, "新增/修改");
        map.put(PermissionAction.DELETE, "删除/作废");
        map.put(PermissionAction.EXPORT, "导出");
        map.put(PermissionAction.IMPORT, "批量导入");
        map.put(PermissionAction.TEMPLATE, "模板配置");
        map.put(PermissionAction.AUDIT, "审核/审计");
        map.put(PermissionAction.EXECUTE, "现场执行");
        map.put(PermissionAction.AMOUNT, "查看金额");
        map.put(PermissionAction.CONTACT, "查看联系方式");
        map.put(PermissionAction.USER, "账号与组织管理");
        map.put(PermissionAction.ARCHIVE, "数据归档");
        map.put(PermissionAction.JOB, "定时任务");
        map.put(PermissionAction.MANAGE, "管理（历史动作，等价于新增+删除）");
        map.put(PermissionAction.ALL, "全部");
        return map;
    }
}
