package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchPersonQual;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.mapper.SchPersonQualMapper;
import com.company.pm.schedule.mapper.SchQualificationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 资质类型维护。 */
@Service
public class SchQualificationService {

    private final SchQualificationMapper mapper;
    private final SchPersonQualMapper personQualMapper;

    public SchQualificationService(SchQualificationMapper mapper, SchPersonQualMapper personQualMapper) {
        this.mapper = mapper;
        this.personQualMapper = personQualMapper;
    }

    public List<SchVos.QualificationVo> list() {
        List<SchQualification> list = mapper.selectList(new LambdaQueryWrapper<SchQualification>()
                .orderByAsc(SchQualification::getId));
        Map<Long, Integer> holders = new HashMap<>();
        for (SchPersonQual q : personQualMapper.selectList(null)) {
            holders.merge(q.getQualificationId(), 1, Integer::sum);
        }
        List<SchVos.QualificationVo> out = new ArrayList<>();
        for (SchQualification q : list) {
            SchVos.QualificationVo vo = new SchVos.QualificationVo();
            vo.setId(q.getId());
            vo.setCode(q.getCode());
            vo.setName(q.getName());
            vo.setValidMonths(q.getValidMonths());
            vo.setActive(q.getActive());
            vo.setRemark(q.getRemark());
            vo.setHolderCount(holders.getOrDefault(q.getId(), 0));
            out.add(vo);
        }
        return out;
    }

    public SchQualification getEntity(Long id) {
        SchQualification q = mapper.selectById(id);
        if (q == null) {
            throw BizException.notFound("资质类型不存在或已删除");
        }
        return q;
    }

    @Transactional
    public Long create(SchQualification req) {
        validate(req);
        checkUnique(req.getCode().trim().toLowerCase(), req.getName().trim(), null);
        SchQualification q = new SchQualification();
        apply(q, req);
        mapper.insert(q);
        return q.getId();
    }

    @Transactional
    public void update(Long id, SchQualification req) {
        SchQualification q = getEntity(id);
        validate(req);
        String code = req.getCode().trim();
        String name = req.getName().trim();
        checkUnique(code, name, id);
        apply(q, req);
        RowGuard.updated(mapper.updateById(q), "资质类型已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long used = personQualMapper.selectCount(new LambdaQueryWrapper<SchPersonQual>()
                .eq(SchPersonQual::getQualificationId, id));
        if (used != null && used > 0) {
            throw BizException.conflict("已有 " + used + " 条人员资质记录使用该类型，不可删除");
        }
        RowGuard.deleted(mapper.deletePhysical(id), "资质类型不存在或已删除");
    }

    private void apply(SchQualification q, SchQualification req) {
        q.setCode(req.getCode().trim().toLowerCase());
        q.setName(req.getName().trim());
        q.setValidMonths(req.getValidMonths() == null ? 0 : req.getValidMonths());
        q.setActive(req.getActive() == null ? 1 : req.getActive());
        q.setRemark(req.getRemark());
    }

    private void validate(SchQualification req) {
        if (req == null || !StringUtils.hasText(req.getCode())) {
            throw BizException.param("资质编码不能为空");
        }
        if (!req.getCode().trim().matches("[A-Za-z0-9_\\-]{1,32}")) {
            throw BizException.param("资质编码仅支持字母、数字、下划线、短横线（1-32 位）");
        }
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("资质名称不能为空");
        }
        if (req.getValidMonths() != null && req.getValidMonths() < 0) {
            throw BizException.param("默认有效期不能为负数");
        }
    }

    private void checkUnique(String code, String name, Long excludeId) {
        Long c1 = mapper.selectCount(new LambdaQueryWrapper<SchQualification>()
                .eq(SchQualification::getCode, code)
                .ne(excludeId != null, SchQualification::getId, excludeId));
        if (c1 != null && c1 > 0) {
            throw BizException.conflict("资质编码已存在：" + code);
        }
        Long c2 = mapper.selectCount(new LambdaQueryWrapper<SchQualification>()
                .eq(SchQualification::getName, name)
                .ne(excludeId != null, SchQualification::getId, excludeId));
        if (c2 != null && c2 > 0) {
            throw BizException.conflict("资质名称已存在：" + name);
        }
    }
}
