package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.JwtService;
import com.company.pm.common.security.LoginUser;
import com.company.pm.system.dto.LoginRequest;
import com.company.pm.system.dto.LoginResponse;
import com.company.pm.system.entity.SysPermission;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.entity.SysUserRole;
import com.company.pm.system.mapper.SysPermissionMapper;
import com.company.pm.system.mapper.SysRoleMapper;
import com.company.pm.system.mapper.SysUserMapper;
import com.company.pm.system.mapper.SysUserRoleMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysPermissionMapper permissionMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(SysUserMapper userMapper, SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper,
                       SysPermissionMapper permissionMapper, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.permissionMapper = permissionMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest req) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.getUsername().trim()));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已停用，请联系管理员");
        }
        LoginUser loginUser = buildLoginUser(user);
        user.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(user);

        LoginResponse resp = new LoginResponse();
        resp.setToken(jwtService.create(loginUser));
        resp.setUserId(user.getId());
        resp.setUsername(user.getUsername());
        resp.setRealName(user.getRealName());
        resp.setPost(user.getPost());
        resp.setMustChangePwd(user.getMustChangePwd());
        resp.setRoles(loginUser.getRoles());
        resp.setPerms(loginUser.getPerms());
        resp.setSuperAdmin(loginUser.getPerms().contains("*:*"));
        return resp;
    }

    public LoginUser buildLoginUser(SysUser user) {
        List<SysUserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, user.getId()));
        Set<Long> roleIds = urs.stream().map(SysUserRole::getRoleId).collect(Collectors.toSet());
        Set<String> roleCodes = new HashSet<>();
        Set<String> perms = new HashSet<>();
        if (!roleIds.isEmpty()) {
            roleMapper.selectBatchIds(roleIds).forEach(r -> roleCodes.add(r.getCode()));
            permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                            .in(SysPermission::getRoleId, roleIds))
                    .forEach(p -> perms.add(p.getModuleCode() + ":" + p.getAction()));
        }
        return new LoginUser(user.getId(), user.getUsername(), user.getRealName(), roleCodes, perms);
    }

    public LoginResponse profile(SysUser user) {
        LoginUser lu = buildLoginUser(user);
        LoginResponse resp = new LoginResponse();
        resp.setUserId(user.getId());
        resp.setUsername(user.getUsername());
        resp.setRealName(user.getRealName());
        resp.setPost(user.getPost());
        resp.setMustChangePwd(user.getMustChangePwd());
        resp.setRoles(lu.getRoles());
        resp.setPerms(lu.getPerms());
        resp.setSuperAdmin(lu.getPerms().contains("*:*"));
        return resp;
    }

    public List<SysRole> allRoles() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
    }
}
