package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inventory.dto.request.CategorySaveRequest;
import com.company.pm.inventory.entity.InvCategory;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.mapper.InvCategoryMapper;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/** 物料分类（自关联树） */
@Service
public class InvCategoryService {

    private final InvCategoryMapper categoryMapper;
    private final InvMaterialMapper materialMapper;

    public InvCategoryService(InvCategoryMapper categoryMapper, InvMaterialMapper materialMapper) {
        this.categoryMapper = categoryMapper;
        this.materialMapper = materialMapper;
    }

    public List<InvCategory> tree() {
        return categoryMapper.selectList(new LambdaQueryWrapper<InvCategory>()
                .orderByAsc(InvCategory::getSortNo).orderByAsc(InvCategory::getCode));
    }

    /** 按名称或编码解析分类（导入用），找不到返回 null */
    public InvCategory resolveByName(String nameOrCode) {
        if (!StringUtils.hasText(nameOrCode)) {
            return null;
        }
        String t = nameOrCode.trim();
        List<InvCategory> list = categoryMapper.selectList(new LambdaQueryWrapper<InvCategory>()
                .eq(InvCategory::getName, t).or().eq(InvCategory::getCode, t));
        return list.isEmpty() ? null : list.get(0);
    }

    @Transactional
    public Long create(CategorySaveRequest req) {
        validate(req);
        InvCategory c = new InvCategory();
        apply(c, req);
        categoryMapper.insert(c);
        AuditContext.setTargetId(c.getId());
        return c.getId();
    }

    @Transactional
    public void update(Long id, CategorySaveRequest req) {
        InvCategory c = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(c, 4000));
        AuditContext.setTargetId(id);
        validate(req);
        apply(c, req);
        categoryMapper.updateById(c);
    }

    @Transactional
    public void delete(Long id) {
        InvCategory c = getEntity(id);
        Long child = categoryMapper.selectCount(new LambdaQueryWrapper<InvCategory>()
                .eq(InvCategory::getParentId, id));
        if (child != null && child > 0) {
            throw BizException.conflict("该分类下存在子分类，不能删除");
        }
        Long mat = materialMapper.selectCount(new LambdaQueryWrapper<InvMaterial>()
                .eq(InvMaterial::getCategoryId, id));
        if (mat != null && mat > 0) {
            throw BizException.conflict("该分类下存在物料，不能删除");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(c, 4000));
        AuditContext.setTargetId(id);
        categoryMapper.deleteById(id);
    }

    private InvCategory getEntity(Long id) {
        InvCategory c = categoryMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("分类不存在或已删除");
        }
        return c;
    }

    private void validate(CategorySaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("分类名称不能为空");
        }
        if (!StringUtils.hasText(req.getCode())) {
            throw BizException.param("分类编码不能为空");
        }
    }

    private void apply(InvCategory c, CategorySaveRequest req) {
        c.setParentId(req.getParentId() == null ? 0L : req.getParentId());
        c.setCode(req.getCode().trim());
        c.setName(req.getName().trim());
        c.setSortNo(req.getSortNo() == null ? 1 : req.getSortNo());
    }
}
