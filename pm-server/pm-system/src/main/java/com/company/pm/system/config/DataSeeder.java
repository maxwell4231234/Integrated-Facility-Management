package com.company.pm.system.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.system.entity.SysDict;
import com.company.pm.system.entity.SysManagePwd;
import com.company.pm.system.entity.SysPermission;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.entity.SysUserRole;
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

/**
 * 初始化种子数据：角色、管理员账号、权限、字典、全局管理密码。
 * 幂等：已存在则跳过，可安全重复启动。
 *
 * 默认账号：admin / Admin@123
 * 默认管理密码：Manage@123（首次上线必须修改）
 */
@Component
@Order(1)
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysDictMapper dictMapper;
    private final SysManagePwdMapper managePwdMapper;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(SysUserMapper userMapper, SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper,
                      SysPermissionMapper permissionMapper, SysDictMapper dictMapper,
                      SysManagePwdMapper managePwdMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.permissionMapper = permissionMapper;
        this.dictMapper = dictMapper;
        this.managePwdMapper = managePwdMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long adminRoleId = ensureRole("ADMIN", "系统管理员");
        Long engineerRoleId = ensureRole("ENGINEER", "工程主管");
        Long operatorRoleId = ensureRole("OPERATOR", "维保执行人");

        // 全模块权限骨架：后续模块接入时按同样粒度授予
        ensurePermission(adminRoleId, "*", "*");
        ensurePermission(engineerRoleId, "maintenance", "view");
        ensurePermission(engineerRoleId, "maintenance", "manage");
        ensurePermission(engineerRoleId, "maintenance", "import");
        ensurePermission(engineerRoleId, "maintenance", "export");
        // 维保报告模板配置：与日常填报分开授权，只有工程主管能改模板，维保执行人只能按模板填
        ensurePermission(engineerRoleId, "maintenance", "template");
        ensurePermission(operatorRoleId, "maintenance", "view");
        ensurePermission(operatorRoleId, "maintenance", "export");

        // 培训管理：工程主管可维护与导入导出，维保执行人只读 + 导出
        ensurePermission(engineerRoleId, "training", "view");
        ensurePermission(engineerRoleId, "training", "manage");
        ensurePermission(engineerRoleId, "training", "import");
        ensurePermission(engineerRoleId, "training", "export");
        ensurePermission(operatorRoleId, "training", "view");

        // 排班管理：工程主管可维护/生成/导出，维保执行人只读 + 导出（看自己的班）
        ensurePermission(engineerRoleId, "schedule", "view");
        ensurePermission(engineerRoleId, "schedule", "manage");
        ensurePermission(engineerRoleId, "schedule", "export");
        ensurePermission(operatorRoleId, "schedule", "view");
        ensurePermission(operatorRoleId, "schedule", "export");

        // 合同管理：工程主管可维护/终止/导出，维保执行人只读 + 导出
        ensurePermission(engineerRoleId, "contract", "view");
        ensurePermission(engineerRoleId, "contract", "manage");
        ensurePermission(engineerRoleId, "contract", "export");
        ensurePermission(operatorRoleId, "contract", "view");
        ensurePermission(operatorRoleId, "contract", "export");

        // 工程施工：工程主管可维护/上报进度/导出，维保执行人只读 + 导出（现场可查资料）
        ensurePermission(engineerRoleId, "project", "view");
        ensurePermission(engineerRoleId, "project", "manage");
        ensurePermission(engineerRoleId, "project", "export");
        ensurePermission(operatorRoleId, "project", "view");
        ensurePermission(operatorRoleId, "project", "export");

        // 作业文件：工程主管可维护/发布/导出，维保执行人只读 + 导出（现场随时查指导书）
        ensurePermission(engineerRoleId, "doc", "view");
        ensurePermission(engineerRoleId, "doc", "manage");
        ensurePermission(engineerRoleId, "doc", "export");
        ensurePermission(operatorRoleId, "doc", "view");
        ensurePermission(operatorRoleId, "doc", "export");

        // 设备台账：工程主管可维护/导入/导出，维保执行人只读 + 导出（现场核对铭牌、扫码查设备）
        ensurePermission(engineerRoleId, "equipment", "view");
        ensurePermission(engineerRoleId, "equipment", "manage");
        ensurePermission(engineerRoleId, "equipment", "import");
        ensurePermission(engineerRoleId, "equipment", "export");
        ensurePermission(operatorRoleId, "equipment", "view");
        ensurePermission(operatorRoleId, "equipment", "export");

        SysUser admin = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "admin"));
        if (admin == null) {
            admin = new SysUser();
            admin.setUsername("admin");
            admin.setPasswordHash(passwordEncoder.encode("Admin@123"));
            admin.setRealName("系统管理员");
            admin.setPost("工程管理");
            admin.setStatus(1);
            admin.setMustChangePwd(0);
            userMapper.insert(admin);
            SysUserRole ur = new SysUserRole();
            ur.setUserId(admin.getId());
            ur.setRoleId(adminRoleId);
            userRoleMapper.insert(ur);
            log.info("已初始化管理员账号 admin / Admin@123");
        }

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
    }

    private Long ensureRole(String code, String name) {
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, code));
        if (role != null) {
            return role.getId();
        }
        role = new SysRole();
        role.setCode(code);
        role.setName(name);
        roleMapper.insert(role);
        return role.getId();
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
