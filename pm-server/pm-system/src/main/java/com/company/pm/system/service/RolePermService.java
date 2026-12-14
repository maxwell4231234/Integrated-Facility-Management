package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.DataScope;
import com.company.pm.common.base.PermissionAction;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.PermissionCatalog;
import com.company.pm.system.dto.PermModuleVo;
import com.company.pm.system.dto.RolePermVo;
import com.company.pm.system.dto.RoleVo;
import com.company.pm.system.entity.SysPermission;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.entity.SysUserRole;
import com.company.pm.system.mapper.SysPermissionMapper;
import com.company.pm.system.mapper.SysRoleMapper;
import com.company.pm.system.mapper.SysUserRoleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色与权限配置：把「改权限要改代码/改库」变成界面操作。
 *
 * <p>权限模型是三档（系统管理员 / 日常操作 / 仅查看），矩阵的行是<b>子模块</b>、列是动作，
 * 动作上下位关系由 {@link PermissionAction} 定义：{@code manage} 蕴含 {@code write} 与 {@code delete}。
 * 界面上不再出现 {@code manage}——它是历史动作，新授权一律用细粒度动作。
 *
 * <p>两个硬约束：
 * <ul>
 *   <li>{@code *:*} 只能属于系统管理员角色，界面不允许授予或收回；</li>
 *   <li>权限写在 JWT 里，改完对**已登录的会话不生效**，需账号重新登录。</li>
 * </ul>
 */
@Service
public class RolePermService {

    private static final Logger log = LoggerFactory.getLogger(RolePermService.class);

    /** 内置角色编码：不允许删除；其中 ADMIN 的权限固定为 *:* */
    private static final Set<String> BUILTIN = Set.of("ADMIN", "ENGINEER", "OPERATOR");
    private static final String ADMIN_CODE = "ADMIN";

    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysUserRoleMapper userRoleMapper;

    public RolePermService(SysRoleMapper roleMapper, SysPermissionMapper permissionMapper,
                           SysUserRoleMapper userRoleMapper) {
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
        this.userRoleMapper = userRoleMapper;
    }

    // ------------------------------------------------------------------ 元数据

    /**
     * 权限矩阵的行定义：**一个子模块一行**，全部由 {@link PermissionCatalog} 生成。
     *
     * <p>上一版这里手写了一份「8 个模块 × 若干动作」的清单，结果是 55 个子模块里有 4 个模块
     * （点检、库存、供应商、任务）在界面上根本勾不到，只能改库。现在不再手写：
     * 目录登记了什么，这里就有什么；新增模块只要目录加一行，界面自动跟上。
     *
     * <p>为什么不给模块留一行「整模块全选」：模块级授权在判定上是「父级覆盖子模块」，
     * 勾了整模块而子模块行不显示，界面上就会出现「看着没勾、实际有权限」的假象。
     * 模块级请求（概览看板、表单下拉、敏感字段掩码）由 {@code LoginUser#hasPerm} 反向聚合子模块授权，
     * 不需要也不应该在这里单独授权。
     */
    public List<PermModuleVo> moduleMeta() {
        List<PermModuleVo> rows = new ArrayList<>();
        for (PermissionCatalog.Module m : PermissionCatalog.modules()) {
            for (PermissionCatalog.Sub s : m.subs()) {
                List<PermModuleVo.Action> actions = new ArrayList<>();
                for (String code : s.actions()) {
                    PermissionCatalog.ActionMeta meta = PermissionCatalog.actionMeta(code);
                    actions.add(new PermModuleVo.Action(code, meta.label(), meta.shortLabel(),
                            meta.hint()));
                }
                rows.add(new PermModuleVo(s.fullCode(m.code()), s.label(), m.code(), m.label(),
                        actions));
            }
        }
        return rows;
    }

    /** 数据范围下拉选项 */
    public List<Map<String, String>> dataScopeOptions() {
        List<Map<String, String>> list = new ArrayList<>();
        for (DataScope s : DataScope.values()) {
            list.add(Map.of("code", s.name(), "label", s.getLabel()));
        }
        return list;
    }

    // ------------------------------------------------------------------ 角色

    public List<RoleVo> listRoles() {
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
                .orderByAsc(SysRole::getId));
        List<RoleVo> out = new ArrayList<>();
        for (SysRole r : roles) {
            RoleVo vo = new RoleVo();
            vo.setId(r.getId());
            vo.setCode(r.getCode());
            vo.setName(r.getName());
            vo.setRemark(r.getRemark());
            vo.setUserCount(userRoleMapper.selectCount(new LambdaQueryWrapper<SysUserRole>()
                    .eq(SysUserRole::getRoleId, r.getId())));
            vo.setBuiltin(BUILTIN.contains(r.getCode()));
            vo.setWildcard(hasWildcard(r.getId()));
            vo.setDataScope(DataScope.of(r.getDataScope()).name());
            out.add(vo);
        }
        return out;
    }

    private boolean hasWildcard(Long roleId) {
        return permissionMapper.selectCount(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getRoleId, roleId)
                .eq(SysPermission::getModuleCode, "*")
                .eq(SysPermission::getAction, "*")) > 0;
    }

    public RolePermVo permsOf(Long roleId) {
        SysRole role = requireRole(roleId);
        RolePermVo vo = new RolePermVo();
        vo.setRoleId(role.getId());
        vo.setCode(role.getCode());
        vo.setName(role.getName());
        vo.setWildcard(hasWildcard(roleId));
        vo.setDataScope(DataScope.of(role.getDataScope()).name());
        List<String> perms = new ArrayList<>();
        if (!vo.getWildcard()) {
            permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                            .eq(SysPermission::getRoleId, roleId)
                            .orderByAsc(SysPermission::getModuleCode)
                            .orderByAsc(SysPermission::getAction))
                    .forEach(p -> perms.add(p.getModuleCode() + ":" + p.getAction()));
        }
        vo.setPerms(perms);
        return vo;
    }

    @Transactional
    public void savePerms(Long roleId, List<String> perms, String dataScope) {
        SysRole role = requireRole(roleId);
        if (ADMIN_CODE.equals(role.getCode())) {
            throw BizException.param("系统管理员角色固定拥有全部权限与全部数据，不需要也不允许修改");
        }
        if (hasWildcard(roleId)) {
            throw BizException.param("该角色是通配授权（*:*），请先收回通配授权再按矩阵配置");
        }
        // 校验：权限码与动作都必须是在权限目录里登记过的，
        // 否则写进库的是一条永远判不通过的授权——界面看着打了勾，实际什么都没开
        Set<String> normalized = new LinkedHashSet<>();
        if (perms != null) {
            for (String p : perms) {
                if (!StringUtils.hasText(p) || !p.contains(":")) {
                    throw BizException.param("权限点格式不对：" + p + "（应为 模块[.子模块]:动作）");
                }
                String[] kv = p.split(":", 2);
                String code = kv[0].trim();
                String action = kv[1].trim();
                if (!PermissionCatalog.isValidCode(code)) {
                    throw BizException.param("未知权限码：" + code + "（未在权限目录登记）");
                }
                if (!PermissionCatalog.allows(code, action)) {
                    throw BizException.param(code + " 不支持动作 " + action
                            + "，可授动作见 GET /api/system/permissions/catalog");
                }
                normalized.add(code + ":" + action);
            }
        }
        // 全量替换：先清后插，保证界面上的勾选就是库里的真实状态
        permissionMapper.delete(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getRoleId, roleId));
        for (String p : normalized) {
            String[] kv = p.split(":", 2);
            SysPermission row = new SysPermission();
            row.setRoleId(roleId);
            row.setModuleCode(kv[0]);
            row.setAction(kv[1]);
            permissionMapper.insert(row);
        }
        // 数据范围与权限一起保存：界面上就是一个「保存」按钮，不该出现权限存了范围没存的中间态
        if (StringUtils.hasText(dataScope)) {
            DataScope scope;
            try {
                scope = DataScope.valueOf(dataScope.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw BizException.param("数据范围只能是 ALL / DEPT / SELF");
            }
            role.setDataScope(scope.name());
            roleMapper.updateById(role);
        }
        log.info("角色 {}({}) 权限已更新为 {} 项，数据范围 {}：{}",
                role.getName(), role.getCode(), normalized.size(), role.getDataScope(), normalized);
    }

    public Long createRole(String code, String name, String remark) {
        if (!StringUtils.hasText(code) || !StringUtils.hasText(name)) {
            throw BizException.param("角色编码与名称都要填");
        }
        if (!code.matches("[A-Za-z][A-Za-z0-9_]{1,31}")) {
            throw BizException.param("角色编码只能用字母开头，字母/数字/下划线，2–32 位");
        }
        String upper = code.trim().toUpperCase();
        if (BUILTIN.contains(upper)) {
            throw BizException.param("内置角色编码 " + upper + " 已被占用");
        }
        Long dup = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, upper));
        if (dup > 0) {
            throw BizException.conflict("角色编码 " + upper + " 已存在");
        }
        SysRole role = new SysRole();
        role.setCode(upper);
        role.setName(name.trim());
        role.setRemark(remark);
        role.setDataScope(DataScope.ALL.name());
        try {
            roleMapper.insert(role);
        } catch (DuplicateKeyException e) {
            // 并发下预检查可能漏掉；唯一键兜底，别把 SQL 异常抛给前端
            throw BizException.conflict("角色编码 " + upper + " 已存在");
        }
        return role.getId();
    }

    public void updateRole(Long id, String name, String remark) {
        SysRole role = requireRole(id);
        if (!StringUtils.hasText(name)) {
            throw BizException.param("角色名称不能为空");
        }
        role.setName(name.trim());
        role.setRemark(remark);
        roleMapper.updateById(role);
    }

    @Transactional
    public void deleteRole(Long id) {
        SysRole role = requireRole(id);
        if (BUILTIN.contains(role.getCode())) {
            throw BizException.param("内置角色「" + role.getName() + "」不能删除，三档模型依赖它");
        }
        Long users = userRoleMapper.selectCount(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getRoleId, id));
        if (users > 0) {
            throw BizException.conflict("该角色还绑着 " + users + " 个账号，先把这些账号换到别的角色再删");
        }
        permissionMapper.delete(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getRoleId, id));
        // 物理删除：sys_role.code 有唯一索引，软删除会让同名角色永远建不回来
        roleMapper.hardDeleteById(id);
    }

    private SysRole requireRole(Long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw BizException.notFound("角色不存在");
        }
        return role;
    }
}
