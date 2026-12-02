package com.company.pm.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.CategorySaveRequest;
import com.company.pm.equipment.dto.vo.CategoryNodeVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpCategory;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.company.pm.equipment.mapper.EqpCategoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 设备分类树：分类决定系统、参数模板与编号缩写，是建账时的第一入口。
 */
@Service
public class EqpCategoryService {

    private final EqpCategoryMapper categoryMapper;
    private final EqpAssetMapper assetMapper;

    public EqpCategoryService(EqpCategoryMapper categoryMapper, EqpAssetMapper assetMapper) {
        this.categoryMapper = categoryMapper;
        this.assetMapper = assetMapper;
    }

    // ---------------------------------------------------------------- 查询

    public List<CategoryNodeVo> tree(Integer activeOnly) {
        LambdaQueryWrapper<EqpCategory> w = new LambdaQueryWrapper<>();
        if (activeOnly != null && activeOnly == 1) {
            w.eq(EqpCategory::getActive, 1);
        }
        w.orderByAsc(EqpCategory::getSort).orderByAsc(EqpCategory::getId);
        List<EqpCategory> all = categoryMapper.selectList(w);

        Map<Long, Long> direct = directCounts();
        Map<Long, CategoryNodeVo> nodes = new HashMap<>();
        for (EqpCategory c : all) {
            nodes.put(c.getId(), toVo(c, direct.getOrDefault(c.getId(), 0L)));
        }
        List<CategoryNodeVo> roots = new ArrayList<>();
        for (EqpCategory c : all) {
            CategoryNodeVo vo = nodes.get(c.getId());
            CategoryNodeVo parent = nodes.get(c.getParentId());
            if (parent == null) {
                roots.add(vo);
            } else {
                parent.getChildren().add(vo);
            }
        }
        for (CategoryNodeVo root : roots) {
            accumulate(root);
        }
        return roots;
    }

    private long accumulate(CategoryNodeVo node) {
        long sum = node.getAssetCount() == null ? 0 : node.getAssetCount();
        for (CategoryNodeVo c : node.getChildren()) {
            sum += accumulate(c);
        }
        node.setAssetCount(sum);
        return sum;
    }

    private Map<Long, Long> directCounts() {
        Map<Long, Long> map = new HashMap<>();
        for (EqpAsset a : assetMapper.selectList(new LambdaQueryWrapper<EqpAsset>()
                .select(EqpAsset::getId, EqpAsset::getCategoryId)
                .eq(EqpAsset::getActive, 1))) {
            if (a.getCategoryId() != null) {
                map.merge(a.getCategoryId(), 1L, Long::sum);
            }
        }
        return map;
    }

    private CategoryNodeVo toVo(EqpCategory c, long assetCount) {
        CategoryNodeVo vo = new CategoryNodeVo();
        vo.setId(c.getId());
        vo.setCode(c.getCode());
        vo.setName(c.getName());
        vo.setParentId(c.getParentId());
        vo.setSystem(c.getSystem());
        vo.setSystemLabel(EqpConstants.sysLabel(c.getSystem()));
        vo.setDefaultCycle(c.getDefaultCycle());
        vo.setDefaultCycleLabel(EqpConstants.cycleLabel(c.getDefaultCycle()));
        vo.setDefaultMode(c.getDefaultMode());
        vo.setDefaultModeLabel(EqpConstants.modeLabel(c.getDefaultMode()));
        vo.setParamTemplate(c.getParamTemplate());
        vo.setAbbr(c.getAbbr());
        vo.setSort(c.getSort());
        vo.setActive(c.getActive());
        vo.setRemark(c.getRemark());
        vo.setAssetCount(assetCount);
        return vo;
    }

    public EqpCategory getEntity(Long id) {
        EqpCategory c = categoryMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("设备分类不存在或已删除");
        }
        return c;
    }

    /** 分类及其所有下级 id（按分类筛选设备时用） */
    public Set<Long> subtreeIds(Long id) {
        Set<Long> ids = new HashSet<>();
        if (id == null) {
            return ids;
        }
        ids.add(id);
        List<EqpCategory> all = categoryMapper.selectList(null);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (EqpCategory c : all) {
                if (c.getParentId() != null && ids.contains(c.getParentId()) && ids.add(c.getId())) {
                    changed = true;
                }
            }
        }
        return ids;
    }

    /** 按分类名称或编码匹配，导入时用 */
    public EqpCategory resolve(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim();
        EqpCategory byCode = categoryMapper.selectOne(new LambdaQueryWrapper<EqpCategory>()
                .eq(EqpCategory::getCode, t).last("LIMIT 1"));
        if (byCode != null) {
            return byCode;
        }
        return categoryMapper.selectOne(new LambdaQueryWrapper<EqpCategory>()
                .eq(EqpCategory::getName, t).last("LIMIT 1"));
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(CategorySaveRequest req) {
        checkCodeUnique(req.getCode(), null);
        EqpCategory c = new EqpCategory();
        apply(c, req);
        categoryMapper.insert(c);
        return c.getId();
    }

    @Transactional
    public void update(Long id, CategorySaveRequest req) {
        EqpCategory c = getEntity(id);
        checkCodeUnique(req.getCode(), id);
        apply(c, req);
        categoryMapper.updateById(c);
    }

    @Transactional
    public void delete(Long id) {
        long children = categoryMapper.selectCount(new LambdaQueryWrapper<EqpCategory>()
                .eq(EqpCategory::getParentId, id));
        if (children > 0) {
            throw BizException.param("该分类下还有子分类，请先处理子分类");
        }
        long assets = assetMapper.selectCount(new LambdaQueryWrapper<EqpAsset>()
                .eq(EqpAsset::getCategoryId, id));
        if (assets > 0) {
            throw BizException.param("该分类下还有 " + assets + " 台设备，不能删除；如不再使用请改为停用");
        }
        categoryMapper.deleteById(id);
    }

    private void apply(EqpCategory c, CategorySaveRequest req) {
        c.setCode(req.getCode().trim());
        c.setName(req.getName().trim());
        c.setParentId(req.getParentId() == null || req.getParentId() <= 0 ? 0L : req.getParentId());
        c.setSystem(StringUtils.hasText(req.getSystem()) ? req.getSystem() : inferSystem(c.getParentId()));
        c.setDefaultCycle(req.getDefaultCycle());
        c.setDefaultMode(req.getDefaultMode());
        c.setParamTemplate(req.getParamTemplate());
        c.setAbbr(req.getAbbr());
        c.setSort(req.getSort() == null ? 100 : req.getSort());
        c.setActive(req.getActive() == null ? 1 : req.getActive());
        c.setRemark(req.getRemark());
    }

    private String inferSystem(Long parentId) {
        if (parentId != null && parentId > 0) {
            EqpCategory parent = categoryMapper.selectById(parentId);
            if (parent != null && StringUtils.hasText(parent.getSystem())) {
                return parent.getSystem();
            }
        }
        return "OTHER";
    }

    private void checkCodeUnique(String code, Long excludeId) {
        LambdaQueryWrapper<EqpCategory> w = new LambdaQueryWrapper<EqpCategory>()
                .eq(EqpCategory::getCode, code.trim());
        if (excludeId != null) {
            w.ne(EqpCategory::getId, excludeId);
        }
        if (categoryMapper.selectCount(w) > 0) {
            throw BizException.conflict("分类编码「" + code + "」已存在");
        }
    }

    /** 编号前缀：分类自身 abbr → 父分类 abbr → 系统缩写 */
    public String abbrOf(EqpCategory c) {
        if (c == null) {
            return "EQP";
        }
        if (StringUtils.hasText(c.getAbbr())) {
            return c.getAbbr().trim().toUpperCase();
        }
        Long pid = c.getParentId();
        int guard = 0;
        while (pid != null && pid > 0 && guard++ < 5) {
            EqpCategory p = categoryMapper.selectById(pid);
            if (p == null) {
                break;
            }
            if (StringUtils.hasText(p.getAbbr())) {
                return p.getAbbr().trim().toUpperCase();
            }
            pid = p.getParentId();
        }
        return EqpConstants.abbr(c.getSystem());
    }
}
