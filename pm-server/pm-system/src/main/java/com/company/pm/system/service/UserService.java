package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.system.dto.UserSaveRequest;
import com.company.pm.system.dto.UserVo;
import com.company.pm.system.entity.SysRole;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.entity.SysUserRole;
import com.company.pm.system.mapper.SysRoleMapper;
import com.company.pm.system.mapper.SysUserMapper;
import com.company.pm.system.mapper.SysUserRoleMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final DeptService deptService;

    public UserService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper,
                       SysRoleMapper roleMapper, PasswordEncoder passwordEncoder,
                       DeptService deptService) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.deptService = deptService;
    }

    public PageResult<UserVo> page(String keyword, Integer status, long page, long size) {
        LambdaQueryWrapper<SysUser> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(SysUser::getUsername, keyword).or().like(SysUser::getRealName, keyword));
        }
        w.eq(status != null, SysUser::getStatus, status).orderByAsc(SysUser::getId);
        Page<SysUser> p = userMapper.selectPage(new Page<>(page, size), w);

        Map<Long, String> roleNameMap = roleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getId, SysRole::getName));
        Map<Long, String> deptNameMap = deptService.nameMap();
        List<UserVo> vos = new ArrayList<>();
        for (SysUser u : p.getRecords()) {
            UserVo vo = new UserVo();
            vo.setId(u.getId());
            vo.setUsername(u.getUsername());
            vo.setRealName(u.getRealName());
            vo.setPost(u.getPost());
            vo.setPhone(u.getPhone());
            vo.setDeptId(u.getDeptId());
            vo.setDeptName(u.getDeptId() == null ? null : deptNameMap.get(u.getDeptId()));
            vo.setStatus(u.getStatus());
            List<Long> roleIds = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                            .eq(SysUserRole::getUserId, u.getId())).stream()
                    .map(SysUserRole::getRoleId).collect(Collectors.toList());
            vo.setRoleIds(roleIds);
            vo.setRoleNames(roleIds.stream().map(roleNameMap::get).filter(java.util.Objects::nonNull)
                    .collect(Collectors.joining("、")));
            vos.add(vo);
        }
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 责任人下拉：只返回启用的用户 */
    public List<Map<String, Object>> options() {
        return userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getStatus, 1).orderByAsc(SysUser::getRealName)).stream()
                .map(u -> Map.<String, Object>of("id", u.getId(), "realName", u.getRealName(),
                        "post", u.getPost() == null ? "" : u.getPost()))
                .collect(Collectors.toList());
    }

    @Transactional
    public Long save(UserSaveRequest req) {
        boolean isNew = req.getId() == null;
        SysUser user;
        if (isNew) {
            Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, req.getUsername().trim()));
            if (exists > 0) {
                throw BizException.conflict("登录账号已存在");
            }
            if (!StringUtils.hasText(req.getPassword())) {
                throw BizException.param("请设置初始密码");
            }
            user = new SysUser();
            user.setUsername(req.getUsername().trim());
            user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        } else {
            user = userMapper.selectById(req.getId());
            if (user == null) {
                throw BizException.notFound("用户不存在");
            }
            if (StringUtils.hasText(req.getPassword())) {
                user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
            }
        }
        user.setRealName(req.getRealName());
        user.setPost(req.getPost());
        user.setPhone(req.getPhone());
        user.setDeptId(req.getDeptId());
        user.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        if (isNew) {
            user.setMustChangePwd(1);
            userMapper.insert(user);
        } else {
            userMapper.updateById(user);
        }
        if (req.getRoleIds() != null) {
            userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, user.getId()));
            for (Long roleId : req.getRoleIds()) {
                SysUserRole ur = new SysUserRole();
                ur.setUserId(user.getId());
                ur.setRoleId(roleId);
                userRoleMapper.insert(ur);
            }
        }
        return user.getId();
    }

    public void resetPassword(Long id, String rawPassword) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setMustChangePwd(1);
        userMapper.updateById(user);
    }

    public void toggleStatus(Long id, Integer status) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        user.setStatus(status);
        userMapper.updateById(user);
    }

    public SysUser getById(Long id) {
        return userMapper.selectById(id);
    }

    /** 跨模块只读：批量取「用户ID -> 姓名」，避免业务模块直接查 sys_user 表 */
    public Map<Long, String> nameMap(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getRealName, (a, b) -> a));
    }

    /** 判断用户是否可用（停用/删除的用户不再生成任务） */
    public boolean isActive(Long id) {
        if (id == null) {
            return false;
        }
        SysUser u = userMapper.selectById(id);
        return u != null && u.getStatus() != null && u.getStatus() == 1;
    }

    /** 按登录账号查用户（导入时按账号匹配责任人） */
    public SysUser findByUsername(String username) {
        if (!StringUtils.hasText(username)) {
            return null;
        }
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username.trim()));
    }
}
