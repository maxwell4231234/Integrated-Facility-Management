package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.system.dto.DeptSaveRequest;
import com.company.pm.system.dto.DeptVo;
import com.company.pm.system.entity.SysDept;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.mapper.SysDeptMapper;
import com.company.pm.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 部门。只做树与归属，不参与权限判定——权限判定看角色的 data_scope + 登录时展开的部门子树。
 */
@Service
public class DeptService {

    private final SysDeptMapper deptMapper;
    private final SysUserMapper userMapper;

    public DeptService(SysDeptMapper deptMapper, SysUserMapper userMapper) {
        this.deptMapper = deptMapper;
        this.userMapper = userMapper;
    }

    /** 全量树（含停用部门，管理页要能看到并改回来） */
    public List<DeptVo> tree() {
        List<SysDept> all = deptMapper.selectList(new LambdaQueryWrapper<SysDept>()
                .orderByAsc(SysDept::getSortNo).orderByAsc(SysDept::getId));
        Map<Long, Long> userCount = userCountByDept();

        Map<Long, DeptVo> index = new LinkedHashMap<>();
        for (SysDept d : all) {
            DeptVo vo = new DeptVo();
            vo.setId(d.getId());
            vo.setParentId(d.getParentId() == null ? 0L : d.getParentId());
            vo.setCode(d.getCode());
            vo.setName(d.getName());
            vo.setLeader(d.getLeader());
            vo.setSortNo(d.getSortNo());
            vo.setStatus(d.getStatus());
            vo.setUserCount(userCount.getOrDefault(d.getId(), 0L));
            index.put(d.getId(), vo);
        }
        List<DeptVo> roots = new ArrayList<>();
        for (DeptVo vo : index.values()) {
            DeptVo parent = vo.getParentId() == null || vo.getParentId() == 0 ? null : index.get(vo.getParentId());
            if (parent == null) {
                roots.add(vo);
            } else {
                parent.getChildren().add(vo);
            }
        }
        return roots;
    }

    /** 下拉用：扁平列表 + 层级前缀，前端直接铺开，不用自己递归 */
    public List<Map<String, Object>> options() {
        List<Map<String, Object>> list = new ArrayList<>();
        walk(tree(), 0, list);
        return list;
    }

    private void walk(List<DeptVo> nodes, int depth, List<Map<String, Object>> out) {
        for (DeptVo n : nodes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.getId());
            m.put("name", n.getName());
            m.put("depth", depth);
            m.put("label", "　".repeat(depth) + n.getName());
            m.put("status", n.getStatus());
            out.add(m);
            walk(n.getChildren(), depth + 1, out);
        }
    }

    public SysDept getEntity(Long id) {
        SysDept d = deptMapper.selectById(id);
        if (d == null) {
            throw BizException.notFound("部门不存在或已删除");
        }
        return d;
    }

    @Transactional
    public Long save(DeptSaveRequest req) {
        String name = req.getName() == null ? "" : req.getName().trim();
        if (name.isEmpty()) {
            throw BizException.param("请输入部门名称");
        }
        Long parentId = req.getParentId() == null ? 0L : req.getParentId();
        SysDept dept;
        if (req.getId() == null) {
            dept = new SysDept();
        } else {
            dept = getEntity(req.getId());
            if (Objects.equals(req.getId(), parentId)) {
                throw BizException.param("上级部门不能选自己");
            }
            if (subtreeIds(req.getId()).contains(parentId)) {
                throw BizException.param("上级部门不能选自己的下级，会形成环");
            }
        }
        checkNameUnique(name, parentId, req.getId());
        dept.setParentId(parentId);
        dept.setCode(req.getCode());
        dept.setName(name);
        dept.setLeader(req.getLeader());
        dept.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        dept.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        if (req.getId() == null) {
            deptMapper.insert(dept);
        } else {
            deptMapper.updateById(dept);
        }
        return dept.getId();
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long children = deptMapper.selectCount(new LambdaQueryWrapper<SysDept>()
                .eq(SysDept::getParentId, id));
        if (children > 0) {
            throw BizException.conflict("该部门下还有 " + children + " 个下级部门，先移走或删掉下级");
        }
        Long users = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getDeptId, id));
        if (users > 0) {
            throw BizException.conflict("该部门下还有 " + users + " 个账号，先把这些账号换到别的部门");
        }
        deptMapper.deleteById(id);
    }

    /** 本部门 + 全部下级的 id（含自己） */
    public Set<Long> subtreeIds(Long deptId) {
        Set<Long> result = new LinkedHashSet<>();
        if (deptId == null) {
            return result;
        }
        result.add(deptId);
        List<SysDept> all = deptMapper.selectList(new LambdaQueryWrapper<SysDept>()
                .select(SysDept::getId, SysDept::getParentId));
        Map<Long, List<Long>> childrenOf = new LinkedHashMap<>();
        for (SysDept d : all) {
            Long p = d.getParentId() == null ? 0L : d.getParentId();
            childrenOf.computeIfAbsent(p, k -> new ArrayList<>()).add(d.getId());
        }
        List<Long> queue = new ArrayList<>(List.of(deptId));
        while (!queue.isEmpty()) {
            Long cur = queue.remove(queue.size() - 1);
            for (Long child : childrenOf.getOrDefault(cur, List.of())) {
                if (result.add(child)) {
                    queue.add(child);
                }
            }
        }
        return result;
    }

    public Map<Long, String> nameMap() {
        return deptMapper.selectList(new LambdaQueryWrapper<SysDept>()
                        .select(SysDept::getId, SysDept::getName))
                .stream().collect(Collectors.toMap(SysDept::getId, SysDept::getName, (a, b) -> a));
    }

    private Map<Long, Long> userCountByDept() {
        Map<Long, Long> map = new LinkedHashMap<>();
        for (SysUser u : userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .select(SysUser::getId, SysUser::getDeptId).isNotNull(SysUser::getDeptId))) {
            map.merge(u.getDeptId(), 1L, Long::sum);
        }
        return map;
    }

    private void checkNameUnique(String name, Long parentId, Long excludeId) {
        Long cnt = deptMapper.selectCount(new LambdaQueryWrapper<SysDept>()
                .eq(SysDept::getName, name)
                .eq(SysDept::getParentId, parentId)
                .ne(excludeId != null, SysDept::getId, excludeId));
        if (cnt != null && cnt > 0) {
            throw BizException.conflict("同级下已经有叫「" + name + "」的部门了");
        }
    }

    /** 给登录用：一次把整棵树读出来，避免登录时多次查库 */
    public List<SysDept> allForScope() {
        return deptMapper.selectList(new LambdaQueryWrapper<SysDept>()
                .select(SysDept::getId, SysDept::getParentId, SysDept::getStatus));
    }
}
