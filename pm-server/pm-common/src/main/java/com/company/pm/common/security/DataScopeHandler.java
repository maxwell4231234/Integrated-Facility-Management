package com.company.pm.common.security;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.company.pm.common.base.DataScope;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 数据范围拦截器：给业务单据的 SELECT / UPDATE / DELETE 自动追加 {@code created_by} 条件。
 *
 * <h3>为什么按 created_by 而不是给每张业务表加 dept_id</h3>
 * 所有业务表都继承了 {@code BaseEntity}，{@code created_by} 本来就有值（AuditFieldHandler 填）。
 * 部门归属通过 {@code created_by IN (SELECT id FROM sys_user WHERE dept_id IN (...))} 反查，
 * 这样 <b>不用改 30 张业务表的结构</b>，也不用给历史数据补 dept_id。
 * 代价是每条列表查询多一个走索引的子查询，在这个数据量级下可以忽略。
 *
 * <h3>为什么只拦白名单里的表</h3>
 * 只拦「用户自己的工作单据」。系统表、字典表、以及被别的模块当选项源用的台账表
 * （{@code mnt_item}、{@code eqp_asset} 等）一律不拦——否则合同模块选维保项目时
 * 会因为项目不归自己而选不出来，把别的模块打断。这是数据范围最容易踩的坑。
 *
 * <h3>放行条件</h3>
 * 无登录态（定时任务、启动播种）、管理员（{@code *:*}）、角色范围 {@code ALL} 都直接返回 null，
 * 不产生任何 SQL 改动。所以默认配置下这个拦截器等于不存在，升级零风险。
 */
public class DataScopeHandler implements MultiDataPermissionHandler {

    private static final Logger log = LoggerFactory.getLogger(DataScopeHandler.class);

    /**
     * 参与数据范围过滤的表 → 归属列。只放「单据类」表。
     * 键一律小写，比较时对表名做小写归一。
     */
    private static final Map<String, String> SCOPED_TABLES = new LinkedHashMap<>();

    static {
        SCOPED_TABLES.put("mnt_work", "created_by");
        SCOPED_TABLES.put("mnt_report", "created_by");
        SCOPED_TABLES.put("trn_plan", "created_by");
        SCOPED_TABLES.put("ctr_contract", "created_by");
        SCOPED_TABLES.put("prj_project", "created_by");
        SCOPED_TABLES.put("doc_file", "created_by");
        SCOPED_TABLES.put("tsk_task", "created_by");
        // 说明（D-G）：trn_record / trn_attach / trn_plan_status / tsk_deliverable 不入白名单，
        // 统一经所属主单据（trn_plan / tsk_task）的可见性校验；统计 SQL 只过滤主表一列，避免叠加少算。

        // 启动即自检：表达式拼错的话，这里就炸，而不是等到线上某次查询才发现
        try {
            CCJSqlParserUtil.parseCondExpression("t.created_by IN (SELECT id FROM sys_user WHERE dept_id IN (1,2))");
        } catch (Exception e) {
            throw new IllegalStateException("数据范围表达式无法被 SQL 解析器识别，请检查 jsqlparser 版本", e);
        }
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        // 专用「忽略数据范围」查询：方法名以 IgnoreScope 结尾，用于跨部门一致性校验/反写
        if (mappedStatementId != null && mappedStatementId.endsWith("IgnoreScope")) {
            return null;
        }
        LoginUser user = UserContext.get();
        if (user == null || !user.limitedData()) {
            return null;
        }
        String tableName = normalize(table);
        String ownerColumn = SCOPED_TABLES.get(tableName);
        if (ownerColumn == null) {
            return null;
        }
        String ref = qualifier(table, tableName) + "." + ownerColumn;
        DataScope scope = user.getDataScope();
        try {
            if (scope == DataScope.SELF) {
                if (user.getId() == null) {
                    return denyAll();
                }
                return CCJSqlParserUtil.parseCondExpression(ref + " = " + user.getId());
            }
            // DEPT：本部门及下级部门的人录的数据
            if (user.getDeptScope().isEmpty()) {
                // 配了部门范围却没给用户分配部门，属于配置错误。这里失败关闭（看不到数据），
                // 不做「自动降级成仅本人」——静默少给数据比明确看不到更难排查。
                log.warn("用户 {} 的角色数据范围是 DEPT，但未分配部门，按无数据返回", user.getUsername());
                return denyAll();
            }
            String deptIds = user.getDeptScope().stream()
                    .map(String::valueOf).collect(Collectors.joining(","));
            return CCJSqlParserUtil.parseCondExpression(
                    ref + " IN (SELECT id FROM sys_user WHERE dept_id IN (" + deptIds + "))");
        } catch (Exception e) {
            // 拼不出来就拒绝，宁可查不到也不越权
            log.error("数据范围条件生成失败 table={} scope={}，已按无数据返回", tableName, scope, e);
            return denyAll();
        }
    }

    private static Expression denyAll() {
        try {
            return CCJSqlParserUtil.parseCondExpression("1 = 0");
        } catch (Exception e) {
            return null;
        }
    }

    /** 表名归一：去掉 schema 前缀，转小写 */
    private static String normalize(Table table) {
        String name = table.getName();
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            name = name.substring(dot + 1);
        }
        name = name.replace("\"", "").replace("`", "").trim();
        return name.toLowerCase();
    }

    /** 有别名用别名，没有就用表名，保证 join 场景下条件不会歧义 */
    private static String qualifier(Table table, String tableName) {
        if (table.getAlias() != null && table.getAlias().getName() != null) {
            return table.getAlias().getName();
        }
        return tableName;
    }
}
