package com.company.pm.common.base;

/**
 * 权限动作登记表。sys_permission.action 取值即本类常量。
 *
 * <p>三档模型（系统管理员 / 日常操作 / 仅查看）的关键是把原来一个 {@code manage}
 * 拆成 {@code write} 与 {@code delete}：
 * <ul>
 *   <li>{@code view}     查询、详情、看板、下拉选项 —— 只读，最低</li>
 *   <li>{@code write}    新增、修改日常业务数据 —— 日常操作档的核心能力</li>
 *   <li>{@code delete}   删除、作废、撤回定稿、回滚、批量重算 —— 只有管理员</li>
 *   <li>{@code export}   导出 Excel</li>
 *   <li>{@code import}   批量导入（一次性写入/覆盖大量数据）</li>
 *   <li>{@code template} 报告模板配置（规则设定）</li>
 *   <li>{@code amount}   敏感字段：金额（合同额、工程额、看板合计）—— 无此权限时接口返回 null</li>
 *   <li>{@code contact}  敏感字段：联系人 / 电话 / 邮箱 —— 无此权限时接口返回掩码</li>
 *   <li>{@code manage}   历史动作，保留为 {@code write ∪ delete} 的并集</li>
 *   <li>{@code audit}    复核类操作：看审计日志、关闭异常单</li>
 *   <li>{@code execute}  现场执行：认领 / 开始 / 提交记录（执行与配置分离的模块专用）</li>
 * </ul>
 *
 * <p>为什么要保留 {@code manage}：老库里已有大量 {@code X:manage} 记录，
 * 判定时让 {@code manage} 蕴含 {@code write} 和 {@code delete}，
 * 这样历史数据一条都不用迁，新三档只需给日常操作档授 {@code write}。
 *
 * @see com.company.pm.common.security.LoginUser#hasPerm(String, String)
 */
public final class PermissionAction {

    /** 查询、详情、看板、下拉选项 */
    public static final String VIEW = "view";
    /** 新增、修改日常业务数据 */
    public static final String WRITE = "write";
    /** 删除、作废、撤回定稿、回滚、批量重算 */
    public static final String DELETE = "delete";
    /** 导出 Excel */
    public static final String EXPORT = "export";
    /** 批量导入 */
    public static final String IMPORT = "import";
    /** 报告模板配置 */
    public static final String TEMPLATE = "template";
    /** 历史并集动作：等价于 write + delete */
    public static final String MANAGE = "manage";
    /** 审计日志查看 */
    public static final String AUDIT = "audit";
    /**
     * 现场执行：认领、开始、提交记录（点检/巡检这类「执行与配置分离」的模块专用）。
     *
     * <p>为什么从 {@code write} 里拆出来：点检员要能在手机上执行任务，
     * 但绝不能改标准（模板、项目库、计划）。给 {@code write} 就等于把标准交出去了，
     * 所以执行单独一个动作，只授给「点检员」这类角色。
     */
    public static final String EXECUTE = "execute";
    /** 敏感字段：金额可见 */
    public static final String AMOUNT = "amount";
    /** 敏感字段：联系方式可见 */
    public static final String CONTACT = "contact";
    /** 通配符 */
    public static final String ALL = "*";

    private PermissionAction() {
    }

    /**
     * 该动作是否被「已持有的动作」蕴含。
     * 用于判定 {@code manage} 覆盖 {@code write}/{@code delete} 这类上下位关系。
     */
    public static boolean impliedBy(String held, String required) {
        if (held == null || required == null) {
            return false;
        }
        if (ALL.equals(held) || held.equals(required)) {
            return true;
        }
        // manage 是 write + delete 的并集
        if (MANAGE.equals(held) && (WRITE.equals(required) || DELETE.equals(required))) {
            return true;
        }
        return false;
    }
}
