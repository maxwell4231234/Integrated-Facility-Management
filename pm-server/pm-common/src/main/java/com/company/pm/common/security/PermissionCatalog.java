package com.company.pm.common.security;

import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.PermissionAction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限目录：模块 → 子模块 → 动作的**唯一真源**。
 *
 * <p>为什么要有这个类：权限以前散在三处——各模块 {@code Constants.MODULE} 只有一个模块码、
 * 注解里写死 action 字符串、种子在 {@code DataSeeder} 里按手写清单播。结果是
 * 「点检模板」和「点检现场执行」共用一个 {@code inspection} 码，
 * 想给某人「只能填报告不能改模板」表达不出来；新加一个模块时谁也不会记得去补种子和前端菜单。
 *
 * <p>现在三件事都以本类为准：
 * <ol>
 *   <li>{@code @RequirePermission(module = "maintenance.reports", action = "write")} ——
 *       {@link PermissionCatalogCheck} 启动时校验：注解里的码必须在这里登记过；</li>
 *   <li>{@code DataSeeder} 按这里播种角色授权，不再手写清单；</li>
 *   <li>前端 {@code GET /api/system/permissions/catalog} 拿这棵树渲染菜单与角色权限树。</li>
 * </ol>
 *
 * <p>权限码格式：{@code <module>} 或 {@code <module>.<submodule>}，动作见 {@link PermissionAction}。
 * 老的纯模块授权（如 {@code maintenance:write}）**继续有效**，
 * 判定时按 {@link PermissionCode#fallbacks} 逐级回退，线上数据一条都不用迁。
 *
 * <p>新增模块/子模块的唯一入口就是这个文件：
 * 加一个 {@code m(...)} / {@code s(...)}，然后跑一次 {@code DataSeeder} 补种即可。
 */
public final class PermissionCatalog {

    /** 子模块：code 是模块内的相对码（如 assets），对外全码是 {@code module.code} */
    public record Sub(String code, String label, Set<String> actions) {
        public String fullCode(String module) {
            return module + "." + code;
        }
    }

    /** 模块 */
    public record Module(String code, String label, List<Sub> subs) {
        public Sub sub(String subCode) {
            for (Sub s : subs) {
                if (s.code().equals(subCode)) {
                    return s;
                }
            }
            return null;
        }
    }

    /**
     * 动作的界面文案。放在这里而不是前端：前端硬编码一份就会和注解里的 action 走散
     * （以前前端只认 8 个动作，{@code execute} 在界面上根本勾不到）。
     *
     * @param label      完整中文名（矩阵表头悬停、权限树用）
     * @param shortLabel 表头短名（列宽有限）
     * @param hint       这个动作实际管什么
     */
    public record ActionMeta(String code, String label, String shortLabel, String hint) {
    }

    private static final List<Module> MODULES = build();

    private static final Map<String, ActionMeta> ACTIONS = actions();

    private static Map<String, ActionMeta> actions() {
        Map<String, ActionMeta> map = new LinkedHashMap<>();
        put(map, PermissionAction.VIEW, "查看", "查看", "列表、详情、看板、下拉选项");
        put(map, PermissionAction.WRITE, "新增/修改", "新增修改", "建单、改单、进度上报、附件上传");
        put(map, PermissionAction.DELETE, "删除/作废", "删除作废", "删除、作废、撤回定稿、回滚、批量重算");
        put(map, PermissionAction.EXPORT, "导出", "导出", "导出 Excel");
        put(map, PermissionAction.IMPORT, "批量导入", "批量导入", "一次性写入或覆盖大量数据，一般只给管理员");
        put(map, PermissionAction.TEMPLATE, "模板配置", "模板配置", "改模板与填报口径，影响所有人录的数据");
        put(map, PermissionAction.AUDIT, "复核", "复核", "复核关闭异常单、查审计日志");
        put(map, PermissionAction.EXECUTE, "现场执行", "现场执行", "认领、开始、提交记录；不含改标准");
        put(map, PermissionAction.AMOUNT, "金额", "金额", "合同额、工程造价；不勾则接口返回空，界面显示 ***");
        put(map, PermissionAction.CONTACT, "联系方式", "联系方式", "联系人、电话、邮箱；不勾则返回掩码");
        put(map, PermissionAction.USER, "账号与组织", "用户权限", "建号停用、重置密码、分配角色、调部门");
        put(map, PermissionAction.ARCHIVE, "数据归档", "归档", "触发归档、查归档台账、下载归档包");
        put(map, PermissionAction.JOB, "定时任务", "任务日志", "手工触发、查任务执行记录");
        put(map, PermissionAction.MANAGE, "历史并集", "manage", "老口径，等价于新增+删除；界面不再提供");
        return Collections.unmodifiableMap(map);
    }

    private static void put(Map<String, ActionMeta> map, String code, String label, String shortLabel,
                            String hint) {
        map.put(code, new ActionMeta(code, label, shortLabel, hint));
    }

    private PermissionCatalog() {
    }

    // ------------------------------------------------------------------ 查询

    public static List<Module> modules() {
        return MODULES;
    }

    public static Module module(String code) {
        for (Module m : MODULES) {
            if (m.code().equals(code)) {
                return m;
            }
        }
        return null;
    }

    /** 所有合法权限码（模块码 + 子模块全码），供自检与前端兜底 */
    public static Set<String> codes() {
        Set<String> out = new LinkedHashSet<>();
        for (Module m : MODULES) {
            out.add(m.code());
            for (Sub s : m.subs()) {
                out.add(s.fullCode(m.code()));
            }
        }
        return Collections.unmodifiableSet(out);
    }

    /** 该码是否已登记（模块码或子模块全码） */
    public static boolean isValidCode(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        String[] p = code.split("\\.", 2);
        Module m = module(p[0]);
        if (m == null) {
            return false;
        }
        return p.length == 1 || m.sub(p[1]) != null;
    }

    /** 该码是否允许某动作；码不存在或动作未登记都返回 false */
    public static boolean allows(String code, String action) {
        String[] p = code.split("\\.", 2);
        Module m = module(p[0]);
        if (m == null) {
            return false;
        }
        if (p.length == 1) {
            for (Sub s : m.subs()) {
                if (s.actions().contains(action)) {
                    return true;
                }
            }
            return false;
        }
        Sub s = m.sub(p[1]);
        return s != null && s.actions().contains(action);
    }

    /** 动作文案；未登记的动作返回以码为名的兜底（不抛异常，界面不能因为少一条文案就白屏） */
    public static ActionMeta actionMeta(String action) {
        ActionMeta meta = ACTIONS.get(action);
        return meta != null ? meta : new ActionMeta(action, action, action, "");
    }

    /** 全部动作（按登记顺序），供前端表头渲染 */
    public static Collection<ActionMeta> actionMetas() {
        return ACTIONS.values();
    }

    /**
     * 取子模块全码（{@code ModuleCode.INSPECTION + "tasks"} → {@code inspection.tasks}）。
     *
     * <p>给播种、SQL 脚本这类「在别处引用子模块」的地方用：子模块没登记就直接抛，
     * 免得往库或代码里写进一个永远判不通过的码。
     */
    public static String subCode(ModuleCode module, String sub) {
        Module m = module(module.getCode());
        if (m == null || m.sub(sub) == null) {
            throw new IllegalArgumentException("未登记的子模块：" + module.getCode() + "." + sub);
        }
        return m.sub(sub).fullCode(m.code());
    }

    // ------------------------------------------------------------------ 登记

    private static Sub s(String code, String label, String... actions) {
        return new Sub(code, label, new LinkedHashSet<>(List.of(actions)));
    }

    private static Module m(String code, String label, Sub... subs) {
        List<Sub> list = new ArrayList<>(List.of(subs));
        return new Module(code, label, Collections.unmodifiableList(list));
    }

    /**
     * 模块与子模块登记表。
     *
     * <p>子模块划分口径：**一个后端 Controller 的路径段 = 一个子模块**（meta 除外）。
     * 这样「注解里的码」和「前端菜单」天然对得上，启动自检也能按路径反查。
     * {@code meta}（表单枚举、下拉字典）与模块概览/看板不单独设子模块，统一用模块级 {@code view}：
     * 它只是渲染表单用的静态枚举，拆细了只会让权限树变成噪音。
     */
    private static List<Module> build() {
        List<Module> list = new ArrayList<>();

        list.add(m("maintenance", "维保管理",
                s("works", "维保作业", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT),
                s("items", "维保项目库", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("reports", "维保报告", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("reportTemplates", "报告模板", PermissionAction.VIEW, PermissionAction.TEMPLATE),
                s("schedule", "维保排程", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("workAttachments", "作业附件", PermissionAction.VIEW, PermissionAction.DELETE)
        ));
        list.add(m("inspection", "点检管理",
                s("templates", "点检模板", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("plans", "点检计划", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("tasks", "点检任务", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.EXECUTE, PermissionAction.DELETE),
                s("records", "点检记录", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.EXECUTE, PermissionAction.AUDIT),
                // 预留：异常单的接口在 S6 落地，先登记码，这样前端菜单与授权不用等到 S6 再改
                s("issues", "异常处理", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.AUDIT),
                s("items", "点检项目库", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("groups", "点检分组", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("qr", "设备二维码", PermissionAction.VIEW, PermissionAction.AUDIT),
                s("reports", "点检报表", PermissionAction.VIEW, PermissionAction.EXPORT),
                s("photos", "现场照片", PermissionAction.VIEW, PermissionAction.EXECUTE),
                s("mobile", "移动端现场", PermissionAction.EXECUTE),
                s("jobs", "点检定时作业", PermissionAction.AUDIT)
        ));
        list.add(m("equipment", "设备管理",
                s("assets", "设备台账", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("categories", "设备分类", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("locations", "位置管理", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("attachments", "设备附件", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE)
        ));
        list.add(m("contract", "合同管理",
                s("contracts", "合同台账", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT,
                        PermissionAction.AMOUNT, PermissionAction.CONTACT)
        ));
        list.add(m("supplier", "供应商管理",
                s("suppliers", "供应商档案", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.AUDIT,
                        PermissionAction.AMOUNT, PermissionAction.CONTACT),
                s("contacts", "联系人", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.CONTACT),
                s("qualifications", "供应商资质", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("evaluations", "供应商评价", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("alerts", "到期提醒", PermissionAction.VIEW)
        ));
        list.add(m("project", "工程管理",
                // contact 是必须的：PrjProjectService 会按 project + PHONE 掩码负责人电话，
                // 少了这个动作，「工程联系人」在界面上永远勾不到、勾了也被掩掉
                s("projects", "工程项目", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.AMOUNT,
                        PermissionAction.CONTACT)
        ));
        list.add(m("task", "任务管理",
                s("tasks", "任务", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("deliverables", "交付物", PermissionAction.VIEW, PermissionAction.WRITE)
        ));
        list.add(m("doc", "文件管理",
                s("files", "文件库", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT)
        ));
        list.add(m("energy", "能源管理",
                s("records", "月度能耗", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("budgets", "能源预算", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT),
                s("analysis", "能源分析", PermissionAction.VIEW, PermissionAction.EXPORT)
        ));
        list.add(m("inventory", "库存管理",
                s("materials", "物料档案", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("warehouses", "仓库", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("stocks", "库存台账", PermissionAction.VIEW),
                s("orders", "出入库单", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("checks", "库存盘点", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("categories", "物料分类", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("locations", "库位", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("suppliers", "库存供应商", PermissionAction.VIEW)
        ));
        list.add(m("schedule", "排班管理",
                s("plans", "排班计划与版本", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT),
                s("schedules", "排班表与调整", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT),
                s("teams", "班组", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("qualifications", "资质", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("shifts", "班次模板", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("positions", "岗位", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("persons", "排班人员", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("rules", "工作休息规则", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("demands", "覆盖需求", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("leaves", "请假审批", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("swaps", "调班审批", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("changes", "变更与重排", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("notices", "排班通知", PermissionAction.VIEW, PermissionAction.WRITE),
                s("self", "员工自助", PermissionAction.VIEW, PermissionAction.WRITE)
        ));
        list.add(m("training", "培训管理",
                s("plans", "培训计划", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.EXPORT, PermissionAction.IMPORT),
                s("records", "培训记录", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE),
                s("attachments", "培训附件", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE)
        ));
        list.add(m("system", "系统管理",
                s("users", "用户账号", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.USER),
                s("roles", "角色与权限", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.USER),
                s("depts", "部门", PermissionAction.VIEW, PermissionAction.WRITE,
                        PermissionAction.DELETE, PermissionAction.USER),
                s("dict", "数据字典", PermissionAction.VIEW, PermissionAction.WRITE),
                s("archives", "数据归档", PermissionAction.ARCHIVE),
                s("auditLogs", "审计日志", PermissionAction.AUDIT),
                s("jobLogs", "定时任务日志", PermissionAction.JOB, PermissionAction.VIEW),
                s("storage", "存储管理", PermissionAction.VIEW, PermissionAction.JOB)
        ));

        return Collections.unmodifiableList(list);
    }

    /** 模块 → 子模块 → 动作 的扁平视图，给前端下拉/调试用 */
    public static Map<String, Map<String, Set<String>>> flat() {
        Map<String, Map<String, Set<String>>> out = new LinkedHashMap<>();
        for (Module m : MODULES) {
            Map<String, Set<String>> subs = new LinkedHashMap<>();
            for (Sub s : m.subs()) {
                subs.put(s.fullCode(m.code()), s.actions());
            }
            out.put(m.code(), subs);
        }
        return out;
    }
}
