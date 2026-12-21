package com.company.pm.system.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.DataScope;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.PermissionAction;
import com.company.pm.common.security.PermissionCatalog;
import com.company.pm.system.entity.SysDept;
import com.company.pm.system.entity.SysDict;
import com.company.pm.system.entity.SysManagePwd;
import com.company.pm.system.entity.SysPermission;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.entity.SysUserRole;
import com.company.pm.system.mapper.SysDeptMapper;
import com.company.pm.system.mapper.SysDictMapper;
import com.company.pm.system.mapper.SysManagePwdMapper;
import com.company.pm.system.mapper.SysPermissionMapper;
import com.company.pm.system.mapper.SysRoleMapper;
import com.company.pm.system.mapper.SysUserMapper;
import com.company.pm.system.mapper.SysUserRoleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 初始化种子数据：角色、演示账号、三档权限、字典、全局管理密码。
 * 幂等：已存在则跳过，可安全重复启动。
 *
 * <p><b>三档权限模型</b>（详见 docs/权限管控方案.md）：
 * <ul>
 *   <li>A 系统管理员 {@code ADMIN}：{@code *:*}，删除、导入、配置、账号全权</li>
 *   <li>B 日常操作 {@code ENGINEER}：每个业务模块「整模块只读 + 逐子模块新增/修改/导出/执行/复核」，
 *       外加系统模块的归档与任务日志；<b>无 delete / import / template / 账号管理</b></li>
 *   <li>C 仅查看 {@code OPERATOR}：每个业务模块的整模块只读，连导出都不给</li>
 *   <li>D 点检员 {@code INSPECTOR}：点检模块只读 + 任务/记录/照片/移动端的 execute</li>
 * </ul>
 *
 * <p><b>清单不写在这里</b>：模块与子模块全部从 {@link PermissionCatalog} 读。
 * 以前这里写着 {@code BIZ_MODULES} 十个模块名，新加模块时忘了改这里，那个模块对所有人都是 403；
 * 现在目录登记即生效，播种只负责「按档位选动作」这条策略。
 *
 * <p>注意：本类只做「补齐」，不删除任何已有授权。老库里 {@code X:manage}、
 * {@code X:import} 这类超配记录由 {@code sql/06-permission-3tier.sql} 一次性清理，
 * 这样现场在界面上按需开的 {@code maintenance:template} 不会被重启冲掉。
 *
 * <p>演示账号：admin / Admin@123（A）、engineer / Test@123（B）、viewer / View@123（C）、
 * inspector / Inspector@123（D）。全局管理密码：Manage@123（首次上线必须修改）。
 */
@Component
@Order(1)
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    /** 系统模块：日常操作档只给归档与任务日志，账号、审计、字典、存储都不给 */
    private static final String SYS_MODULE = ModuleCode.SYSTEM.getCode();

    /** 日常操作档不授的动作：会毁数据或改口径的，一律只给管理员 */
    private static final Set<String> WITHHELD = Set.of(
            PermissionAction.DELETE, PermissionAction.IMPORT, PermissionAction.TEMPLATE,
            PermissionAction.USER, PermissionAction.ARCHIVE, PermissionAction.JOB);

    /** 敏感字段动作：不勾则接口返回空或掩码 */
    private static final Set<String> SENSITIVE = Set.of(
            PermissionAction.AMOUNT, PermissionAction.CONTACT);

    /**
     * 敏感字段只对这两个模块开给日常操作档。
     *
     * <p>供应商档案也登记了 amount/contact，但供应商报价、对接人电话属商务信息，
     * 日常操作档默认不给——要在界面上勾也随时能加。
     */
    private static final Set<String> SENSITIVE_MODULES = Set.of(
            ModuleCode.CONTRACT.getCode(), ModuleCode.PROJECT.getCode());

    /**
     * 点检员能「执行」的子模块：任务（认领/开始）、记录（提交/修订）、现场照片、移动端。
     * 模板、项目库、计划、分组一律只读——执行与配置分离是这套权限模型的出发点。
     */
    private static final Set<String> INSPECTOR_EXECUTE = Set.of(
            "tasks", "records", "photos", "mobile");

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysDictMapper dictMapper;
    private final SysManagePwdMapper managePwdMapper;
    private final SysDeptMapper deptMapper;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(SysUserMapper userMapper, SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper,
                      SysPermissionMapper permissionMapper, SysDictMapper dictMapper,
                      SysManagePwdMapper managePwdMapper, SysDeptMapper deptMapper,
                      PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.permissionMapper = permissionMapper;
        this.dictMapper = dictMapper;
        this.managePwdMapper = managePwdMapper;
        this.deptMapper = deptMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        // ---- 三个内置角色（编码固定不变，名称随三档语义） ----
        Long adminRoleId = ensureRole("ADMIN", "系统管理员");
        Long engineerRoleId = ensureRole("ENGINEER", "日常操作");
        Long operatorRoleId = ensureRole("OPERATOR", "仅查看");
        // 点检员：只能在手机上认领/执行/提交，不能改标准（模板、项目库、计划）
        Long inspectorRoleId = ensureRole("INSPECTOR", "点检员");

        // ---- A 系统管理员：全部放开 ----
        ensurePermission(adminRoleId, "*", "*");

        // ---- B 日常操作：逐子模块授权（清单来自目录） ----
        for (PermissionCatalog.Module m : PermissionCatalog.modules()) {
            if (SYS_MODULE.equals(m.code())) {
                continue;
            }
            for (PermissionCatalog.Sub s : m.subs()) {
                String code = s.fullCode(m.code());
                for (String action : s.actions()) {
                    // 会毁数据/改口径的动作不发；敏感字段只给指定模块
                    if (WITHHELD.contains(action)) {
                        continue;
                    }
                    if (SENSITIVE.contains(action) && !SENSITIVE_MODULES.contains(m.code())) {
                        continue;
                    }
                    ensurePermission(engineerRoleId, code, action);
                }
            }
        }
        // 系统模块只给「版本归档」和「定时任务日志」；账号、审计、字典、存储不给
        ensurePermission(engineerRoleId,
                PermissionCatalog.subCode(ModuleCode.SYSTEM, "archives"), PermissionAction.ARCHIVE);
        ensurePermission(engineerRoleId,
                PermissionCatalog.subCode(ModuleCode.SYSTEM, "jobLogs"), PermissionAction.JOB);

        // ---- D 点检员：只看和执行，标准与配置（模板/项目库/计划/分组）只读 ----
        for (PermissionCatalog.Sub s : PermissionCatalog.module(ModuleCode.INSPECTION.getCode()).subs()) {
            String code = s.fullCode(ModuleCode.INSPECTION.getCode());
            if (s.actions().contains(PermissionAction.VIEW)) {
                ensurePermission(inspectorRoleId, code, PermissionAction.VIEW);
            }
            if (INSPECTOR_EXECUTE.contains(s.code()) && s.actions().contains(PermissionAction.EXECUTE)) {
                ensurePermission(inspectorRoleId, code, PermissionAction.EXECUTE);
            }
        }

        // ---- C 仅查看：只看不改；导出默认不给，需要时在权限表里单独开某子模块的 export ----
        for (PermissionCatalog.Module m : PermissionCatalog.modules()) {
            if (SYS_MODULE.equals(m.code())) {
                continue;
            }
            for (PermissionCatalog.Sub s : m.subs()) {
                if (s.actions().contains(PermissionAction.VIEW)) {
                    ensurePermission(operatorRoleId, s.fullCode(m.code()), PermissionAction.VIEW);
                }
            }
        }

        // ---- 员工自助：只读角色（OPERATOR）只给查看；可提交申请的角色才给 write（否则只读角色可写排班相关数据） ----
        String selfCode = PermissionCatalog.subCode(ModuleCode.SCHEDULE, "self");
        ensurePermission(operatorRoleId, selfCode, PermissionAction.VIEW);
        for (Long roleId : new Long[]{engineerRoleId, inspectorRoleId}) {
            ensurePermission(roleId, selfCode, PermissionAction.VIEW);
            ensurePermission(roleId, selfCode, PermissionAction.WRITE);
        }

        // ---- 部门（仅在部门表为空时播种，已有部门的现场不动） ----
        // 注意「空表判断」只能做一次：逐次判断的话，插了第一个部门后后面的就全被跳过了
        Long rootDept = null;
        Long maintDept = null;
        Long serviceDept = null;
        Long deptCount = deptMapper.selectCount(new LambdaQueryWrapper<SysDept>());
        if (deptCount == null || deptCount == 0) {
            rootDept = createDept(null, "工程管理部", "D001", "李工", 1);
            maintDept = createDept(rootDept, "维保组", "D001-1", null, 1);
            createDept(rootDept, "工程施工组", "D001-2", null, 2);
            serviceDept = createDept(null, "客户服务部", "D002", null, 2);
        }

        // ---- 三档演示账号（已存在则不动，不覆盖现场改过的密码与部门） ----
        ensureUser("admin", "Admin@123", "系统管理员", "工程管理", adminRoleId, rootDept);
        ensureUser("engineer", "Test@123", "李工", "工程主管", engineerRoleId, maintDept);
        ensureUser("viewer", "View@123", "只读查看", "查看", operatorRoleId, serviceDept);
        ensureUser("inspector", "Inspector@123", "点检员", "点检工", inspectorRoleId, maintDept);

        SysManagePwd pwd = managePwdMapper.selectById(1L);
        if (pwd == null) {
            pwd = new SysManagePwd();
            pwd.setId(1L);
            pwd.setPasswordHash(passwordEncoder.encode("Manage@123"));
            pwd.setFailCount(0);
            pwd.setUpdatedAt(LocalDateTime.now());
            managePwdMapper.insert(pwd);
            log.info("已初始化全局管理密码 Manage@123（请尽快修改）");
        }

        // 点检相关字典（前端下拉也可走 /api/inspection/meta，字典用于系统管理里统一维护）
        seedDict("ins_item_type", new String[][]{
                {"CHECK", "勾选"}, {"NUMBER", "数值"}, {"TEXT", "文本"},
                {"PHOTO", "拍照"}, {"SINGLE", "单选"}, {"MULTI", "多选"}
        });
        seedDict("ins_judge_type", new String[][]{
                {"NORMAL", "无阈值判定"}, {"RANGE", "数值区间"},
                {"OPTION", "选项合格项"}, {"NONE", "不判定"}
        });
        seedDict("ins_cycle_type", new String[][]{
                {"DAY", "每天"}, {"WEEK", "每周"}, {"HALF_MONTH", "每半月"},
                {"MONTH", "每月"}, {"QUARTER", "每季度"}, {"CUSTOM_DAYS", "每 N 天"}
        });
        seedDict("ins_task_status", new String[][]{
                {"PENDING", "待执行"}, {"IN_PROGRESS", "执行中"}, {"DONE", "已完成"},
                {"TIMEOUT", "已超时"}, {"VOID", "已作废"}
        });
        seedDict("ins_issue_level", new String[][]{
                {"LOW", "低"}, {"MEDIUM", "中"}, {"HIGH", "高"}, {"URGENT", "紧急"}
        });
        seedDict("ins_issue_status", new String[][]{
                {"OPEN", "待受理"}, {"ACK", "已受理"}, {"PROCESSING", "处理中"},
                {"RESOLVED", "已处理"}, {"CLOSED", "已关闭"}, {"CANCELLED", "已取消"}
        });
        seedDict("ins_issue_source", new String[][]{
                {"RECORD", "点检不合格"}, {"TIMEOUT", "点检超时"},
                {"CONSECUTIVE", "连续不合格"}, {"MANUAL", "人工上报"}
        });

        // 维保相关字典
        seedDict("mnt_category", new String[][]{
                {"AC", "空调系统"}, {"ELEVATOR", "电梯系统"}, {"PLUMBING", "给排水系统"},
                {"FIRE", "消防系统"}, {"POWER", "配电系统"}, {"SECURITY", "安防系统"}, {"OTHER", "其他"}
        });
        seedDict("mnt_frequency", new String[][]{
                {"DAY", "按天"}, {"WEEK", "按周"}, {"MONTH", "按月"},
                {"QUARTER", "按季度"}, {"HALF_YEAR", "按半年"}, {"YEAR", "按年"}, {"ONCE", "一次性"}
        });
        seedDict("mnt_task_status", new String[][]{
                {"PENDING", "待执行"}, {"DOING", "执行中"}, {"DONE", "已完成"},
                {"OVERDUE", "已逾期"}, {"CANCELLED", "已取消"}
        });
        seedDict("mnt_plan_status", new String[][]{
                {"DRAFT", "草稿"}, {"PUBLISHED", "已发布"}, {"CLOSED", "已关闭"}
        });

        // 培训相关字典（前端下拉也可以走 /api/training/meta，字典用于系统管理里统一维护）
        seedDict("trn_form", new String[][]{
                {"CENTER", "集中授课"}, {"ONSITE", "现场实操"}, {"ONLINE", "线上学习"}
        });
        seedDict("trn_plan_status", new String[][]{
                {"DRAFT", "草稿"}, {"PUBLISHED", "已发布"}, {"CLOSED", "已关闭"}
        });
        seedDict("trn_attach_kind", new String[][]{
                {"material", "培训课件"}, {"sign", "签到表"}, {"photo", "现场照片"}, {"other", "其他资料"}
        });

        // 排班相关字典
        seedDict("sch_status", new String[][]{
                {"WORK", "上班"}, {"REST", "休息"}, {"LEAVE", "请假"}
        });
        seedDict("sch_source", new String[][]{
                {"AUTO", "自动生成"}, {"MANUAL", "手工调整"}
        });
        seedDict("sch_version_action", new String[][]{
                {"SAVE", "保存"}, {"CONFIRM", "确认"}, {"ROLLBACK", "回滚"}
        });
        // 岗位休息规则 / 星期（排班需求矩阵用）
        seedDict("sch_rule_type", new String[][]{
                {"MONTH_REST", "月休N天"}, {"CYCLE", "上X休Y轮转"}, {"WEEKEND", "固定星期休"}
        });
        seedDict("sch_weekday", new String[][]{
                {"1", "周一"}, {"2", "周二"}, {"3", "周三"}, {"4", "周四"},
                {"5", "周五"}, {"6", "周六"}, {"7", "周日"}
        });

        // 合同相关字典
        seedDict("ctr_type", new String[][]{
                {"SERVICE", "服务类"}, {"ENGINEERING", "工程类"}, {"PURCHASE", "采购类"}
        });
        seedDict("ctr_status", new String[][]{
                {"ACTIVE", "生效中"}, {"EXPIRED", "已到期"}, {"TERMINATED", "已终止"}
        });
        seedDict("ctr_pay_method", new String[][]{
                {"MONTH", "按月支付"}, {"QUARTER", "按季支付"}, {"HALF_YEAR", "按半年支付"},
                {"YEAR", "按年支付"}, {"ONCE", "一次性支付"}, {"PROGRESS", "按进度支付"}
        });

        // 工程施工字典
        seedDict("prj_type", new String[][]{
                {"RENOVATE", "改造工程"}, {"REPAIR", "维修工程"},
                {"NEWBUILD", "新建工程"}, {"SUPPORT", "配套工程"}
        });
        seedDict("prj_status", new String[][]{
                {"PLANNING", "待开工"}, {"DOING", "施工中"},
                {"PAUSED", "暂停"}, {"DONE", "已完工"}
        });
        seedDict("prj_doc_category", new String[][]{
                {"SCHEME", "施工方案"}, {"HIDDEN", "隐蔽验收记录"},
                {"COMPLETION", "竣工资料"}, {"DRAWING", "施工图纸"}, {"OTHER", "其他资料"}
        });

        // 仓库管理字典
        seedDict("inv_kind", new String[][]{
                {"PART", "备件"}, {"MATERIAL", "物料"}, {"TOOL", "工具"}, {"CONSUMABLE", "耗材"}
        });
        seedDict("inv_order_in_type", new String[][]{
                {"PURCHASE", "采购入库"}, {"RETURN", "退料入库"},
                {"GAIN", "盘盈入库"}, {"OTHER_IN", "其他入库"}
        });
        seedDict("inv_order_out_type", new String[][]{
                {"PICK", "领用出库"}, {"BORROW", "借用出库"}, {"SCRAP", "报损出库"},
                {"LOSS", "盘亏出库"}, {"OTHER_OUT", "其他出库"}
        });
        seedDict("inv_order_status", new String[][]{
                {"DRAFT", "草稿"}, {"DONE", "已过账"}, {"VOID", "已作废"}
        });
        // 工程任务字典
        seedDict("tsk_type", new String[][]{
                {"DAILY", "日常运维"}, {"INSPECT", "巡检排查"}, {"RECTIFY", "专项整改"},
                {"EMERGENCY", "应急抢修"}, {"OVERHAUL", "定期大修"}, {"OTHER", "其他"}
        });
        seedDict("tsk_priority", new String[][]{
                {"P0", "P0 紧急"}, {"P1", "P1 高"}, {"P2", "P2 中"}, {"P3", "P3 低"}
        });
        seedDict("tsk_status", new String[][]{
                {"TODO", "未开始"}, {"DOING", "进行中"}, {"DONE", "已完成"},
                {"OVERDUE", "已逾期"}, {"CANCELLED", "已取消"}
        });
        seedDict("tsk_deliverable_type", new String[][]{
                {"REPORT", "报告"}, {"LIST", "清单"}, {"PHOTO", "照片"},
                {"DRAWING", "图纸"}, {"DOC", "文档"}, {"OTHER", "其他"}
        });
        // 供应商字典
        seedDict("sup_type", new String[][]{
                {"SERVICE", "服务类"}, {"ENGINEERING", "工程类"}, {"MATERIAL", "物资类"},
                {"LEASE", "租赁类"}, {"OTHER", "其他"}
        });
        seedDict("sup_status", new String[][]{
                {"PENDING", "待准入"}, {"QUALIFIED", "合格"},
                {"SUSPENDED", "暂停"}, {"BLACKLIST", "黑名单"}
        });
        seedDict("sup_qual_type", new String[][]{
                {"BUSINESS_LICENSE", "营业执照"}, {"QUAL_CERT", "资质证书"},
                {"SAFETY_CERT", "安全生产许可证"}, {"ISO", "体系认证"}, {"OTHER", "其他"}
        });
    }

    private Long ensureRole(String code, String name) {
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, code));
        if (role != null) {
            // 角色名随三档语义同步（老库里 ENGINEER 叫「工程主管」、OPERATOR 叫「维保执行人」）
            if (!name.equals(role.getName())) {
                role.setName(name);
                roleMapper.updateById(role);
                log.info("角色 {} 名称更新为「{}」", code, name);
            }
            return role.getId();
        }
        role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setDataScope(DataScope.ALL.name());
        roleMapper.insert(role);
        return role.getId();
    }

    /** 演示账号：只在不存在时创建，不覆盖现场已改过的密码与部门 */
    private void ensureUser(String username, String rawPassword, String realName, String post,
                            Long roleId, Long deptId) {
        SysUser exist = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (exist != null) {
            return;
        }
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRealName(realName);
        user.setPost(post);
        user.setDeptId(deptId);
        user.setStatus(1);
        user.setMustChangePwd(0);
        userMapper.insert(user);
        SysUserRole ur = new SysUserRole();
        ur.setUserId(user.getId());
        ur.setRoleId(roleId);
        userRoleMapper.insert(ur);
        log.info("已初始化演示账号 {}（{}）", username, realName);
    }

    /**
     * 新建部门。只在部门表为空时被调用（空表判断由调用方做一次），
     * 所以这里不做存在性检查，也不会往现场已有的组织结构里塞东西。
     */
    private Long createDept(Long parentId, String name, String code, String leader, int sortNo) {
        SysDept d = new SysDept();
        d.setParentId(parentId == null ? 0L : parentId);
        d.setName(name);
        d.setCode(code);
        d.setLeader(leader);
        d.setSortNo(sortNo);
        d.setStatus(1);
        deptMapper.insert(d);
        log.info("已初始化部门 {}", name);
        return d.getId();
    }

    private void ensurePermission(Long roleId, String module, String action) {
        Long cnt = permissionMapper.selectCount(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getRoleId, roleId)
                .eq(SysPermission::getModuleCode, module)
                .eq(SysPermission::getAction, action));
        if (cnt == 0) {
            SysPermission p = new SysPermission();
            p.setRoleId(roleId);
            p.setModuleCode(module);
            p.setAction(action);
            permissionMapper.insert(p);
        }
    }

    private void seedDict(String type, String[][] items) {
        List<SysDict> exists = dictMapper.selectList(new LambdaQueryWrapper<SysDict>()
                .eq(SysDict::getDictType, type));
        int sort = 1;
        for (String[] kv : items) {
            boolean has = exists.stream().anyMatch(d -> d.getDictCode().equals(kv[0]));
            if (!has) {
                SysDict d = new SysDict();
                d.setDictType(type);
                d.setDictCode(kv[0]);
                d.setDictLabel(kv[1]);
                d.setSort(sort);
                dictMapper.insert(d);
            }
            sort++;
        }
    }
}
