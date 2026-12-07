package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.query.SupplierQuery;
import com.company.pm.supplier.dto.request.SupplierSaveRequest;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.dto.vo.SupplierVo;
import com.company.pm.supplier.entity.SupQualification;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupQualificationMapper;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 供应商主档：查询（S1）+ CRUD 与编码生成（S2）。
 * 准入状态不在此处修改，只能走 S4 的 /status 接口。
 */
@Service
public class SupSupplierService {

    private final SupSupplierMapper supplierMapper;
    private final SupQualificationMapper qualificationMapper;
    private final SeqService seqService;
    /**
     * 仅用于删除前的「是否有生效合同」校验。
     * supplier 模块不能依赖 contract 模块（否则与 contract → supplier 形成环），
     * 故此处用只读裸 SQL 查 ctr_contract。全模块仅此一处，勿再扩散。
     */
    private final JdbcTemplate jdbcTemplate;

    public SupSupplierService(SupSupplierMapper supplierMapper,
                              SupQualificationMapper qualificationMapper,
                              SeqService seqService,
                              JdbcTemplate jdbcTemplate) {
        this.supplierMapper = supplierMapper;
        this.qualificationMapper = qualificationMapper;
        this.seqService = seqService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 台账分页 */
    public PageResult<SupplierVo> page(SupplierQuery q) {
        LambdaQueryWrapper<SupSupplier> w = new LambdaQueryWrapper<>();
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(SupSupplier::getCode, kw)
                    .or().like(SupSupplier::getName, kw)
                    .or().like(SupSupplier::getShortName, kw)
                    .or().like(SupSupplier::getContact, kw));
        }
        w.eq(q.getActive() != null, SupSupplier::getActive, q.getActive());
        w.eq(q.getSupplierType() != null && !q.getSupplierType().isBlank(),
                SupSupplier::getSupplierType, q.getSupplierType());
        w.eq(q.getStatus() != null && !q.getStatus().isBlank(),
                SupSupplier::getStatus, q.getStatus());
        w.eq(q.getLevel() != null && !q.getLevel().isBlank(), SupSupplier::getLevel, q.getLevel());
        w.orderByAsc(SupSupplier::getCode);

        Page<SupSupplier> p = supplierMapper.selectPage(q.toPage(), w);
        List<SupplierVo> vos = p.getRecords().stream().map(SupplierVo::of).collect(Collectors.toList());
        fillExpiringQualCount(vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 下拉列表。默认只返回合格供应商（可用于签合同/建单据）；
     * includeAll=true 时返回全部（台账维护、历史数据回填用）。
     */
    public List<SupOption> listOptions(boolean includeAll) {
        LambdaQueryWrapper<SupSupplier> w = new LambdaQueryWrapper<>();
        w.eq(SupSupplier::getActive, 1);
        if (!includeAll) {
            w.eq(SupSupplier::getStatus, SupConstants.STATUS_QUALIFIED);
        }
        w.orderByAsc(SupSupplier::getCode);
        return supplierMapper.selectList(w).stream().map(SupOption::of).collect(Collectors.toList());
    }

    /** 主档详情（不含子表，子表在各自接口） */
    public SupSupplier getEntity(Long id) {
        SupSupplier s = supplierMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("供应商不存在");
        }
        return s;
    }

    public SupplierVo detail(Long id) {
        SupplierVo v = SupplierVo.of(getEntity(id));
        fillExpiringQualCount(List.of(v));
        return v;
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(SupplierSaveRequest req) {
        validate(req, null);
        SupSupplier s = new SupSupplier();
        apply(s, req);
        // 编码一律后端生成，不接受前端传入
        s.setCode(generatedCode());
        // 准入状态只能走 /status，新建一律待准入
        s.setStatus(SupConstants.STATUS_PENDING);
        supplierMapper.insert(s);
        AuditContext.setTargetId(s.getId());
        return s.getId();
    }

    @Transactional
    public void update(Long id, SupplierSaveRequest req) {
        SupSupplier s = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(s, 4000));
        AuditContext.setTargetId(id);
        validate(req, id);
        apply(s, req);
        // 编码与准入状态不随编辑变化
        supplierMapper.updateById(s);
    }

    @Transactional
    public void delete(Long id) {
        SupSupplier s = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(s, 4000));
        AuditContext.setTargetId(id);
        Integer activeContracts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ctr_contract WHERE supplier_id = ? AND status = 'ACTIVE' AND deleted = 0",
                Integer.class, id);
        if (activeContracts != null && activeContracts > 0) {
            throw new BizException(SupConstants.ERR_HAS_ACTIVE_CONTRACT,
                    "该供应商还有 " + activeContracts + " 份生效合同，不能删除，请先终止合同或改为暂停");
        }
        supplierMapper.deleteById(id);
    }

    /**
     * 录入前查重。信用代码重复是硬错误（保存时直接拒绝），名称重复只做提示。
     * excludeId 用于编辑时排除自身。
     */
    public Map<String, Object> check(String name, String creditCode, Long excludeId) {
        Map<String, Object> result = new LinkedHashMap<>();
        boolean creditDup = false;
        boolean nameDup = false;
        if (StringUtils.hasText(creditCode)) {
            LambdaQueryWrapper<SupSupplier> w = new LambdaQueryWrapper<SupSupplier>()
                    .eq(SupSupplier::getCreditCode, creditCode.trim());
            if (excludeId != null) {
                w.ne(SupSupplier::getId, excludeId);
            }
            creditDup = supplierMapper.selectCount(w) > 0;
        }
        if (StringUtils.hasText(name)) {
            LambdaQueryWrapper<SupSupplier> w = new LambdaQueryWrapper<SupSupplier>()
                    .eq(SupSupplier::getName, name.trim());
            if (excludeId != null) {
                w.ne(SupSupplier::getId, excludeId);
            }
            nameDup = supplierMapper.selectCount(w) > 0;
        }
        result.put("creditDup", creditDup);
        result.put("nameDup", nameDup);
        return result;
    }

    private void validate(SupplierSaveRequest req, Long excludeId) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("供应商名称不能为空");
        }
        String type = StringUtils.hasText(req.getSupplierType())
                ? req.getSupplierType().trim() : SupConstants.TYPE_SERVICE;
        if (!SupConstants.isType(type)) {
            throw BizException.param("供应商类型不合法：" + type);
        }
        if (StringUtils.hasText(req.getCreditCode())) {
            LambdaQueryWrapper<SupSupplier> w = new LambdaQueryWrapper<SupSupplier>()
                    .eq(SupSupplier::getCreditCode, req.getCreditCode().trim());
            if (excludeId != null) {
                w.ne(SupSupplier::getId, excludeId);
            }
            if (supplierMapper.selectCount(w) > 0) {
                throw new BizException(SupConstants.ERR_CREDIT_DUP, "统一社会信用代码已存在");
            }
        }
    }

    private void apply(SupSupplier s, SupplierSaveRequest req) {
        s.setName(req.getName().trim());
        s.setShortName(trimToNull(req.getShortName()));
        s.setCreditCode(trimToNull(req.getCreditCode()));
        s.setSupplierType(StringUtils.hasText(req.getSupplierType())
                ? req.getSupplierType().trim() : SupConstants.TYPE_SERVICE);
        s.setContact(trimToNull(req.getContact()));
        s.setPhone(trimToNull(req.getPhone()));
        s.setEmail(trimToNull(req.getEmail()));
        s.setAddress(trimToNull(req.getAddress()));
        s.setTaxNo(trimToNull(req.getTaxNo()));
        s.setBankName(trimToNull(req.getBankName()));
        s.setBankAccount(trimToNull(req.getBankAccount()));
        s.setCategoryScope(trimToNull(req.getCategoryScope()));
        s.setCooperateStart(req.getCooperateStart());
        s.setRemark(trimToNull(req.getRemark()));
        s.setActive(req.getActive() == null ? Integer.valueOf(1) : req.getActive());
    }

    private String trimToNull(String v) {
        return StringUtils.hasText(v) ? v.trim() : null;
    }

    /** SUP-0001，跨日不重置（固定归零日） */
    private String generatedCode() {
        long seq = seqService.next("sup_supplier_code", LocalDate.of(2020, 1, 1));
        return String.format("SUP-%04d", seq);
    }

    /** 统计各供应商 30 天内到期（含已过期）的有效资质数量 */
    private void fillExpiringQualCount(List<SupplierVo> vos) {
        if (vos.isEmpty()) {
            return;
        }
        LocalDate limit = LocalDate.now().plusDays(SupConstants.QUAL_EXPIRE_WARN_DAYS);
        List<Long> ids = vos.stream().map(SupplierVo::getId).collect(Collectors.toList());
        List<SupQualification> quals = qualificationMapper.selectList(
                new LambdaQueryWrapper<SupQualification>()
                        .in(SupQualification::getSupplierId, ids)
                        .isNotNull(SupQualification::getExpireDate)
                        .le(SupQualification::getExpireDate, limit));
        for (SupplierVo v : vos) {
            long cnt = quals.stream()
                    .filter(x -> v.getId().equals(x.getSupplierId()))
                    .count();
            v.setExpiringQualCount((int) cnt);
        }
    }
}
