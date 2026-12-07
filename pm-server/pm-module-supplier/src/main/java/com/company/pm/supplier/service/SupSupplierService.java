package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.ErrorCode;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.manage.ManageAuthService;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.query.SupplierQuery;
import com.company.pm.supplier.dto.request.StatusChangeRequest;
import com.company.pm.supplier.dto.request.SupplierSaveRequest;
import com.company.pm.supplier.dto.vo.StatusLogVo;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.dto.vo.SupplierVo;
import com.company.pm.supplier.entity.SupQualification;
import com.company.pm.supplier.entity.SupStatusLog;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupQualificationMapper;
import com.company.pm.supplier.mapper.SupStatusLogMapper;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 供应商主档：查询（S1）+ CRUD 与编码生成（S2）+ 准入状态机与流转日志（S4）。
 * 准入状态不在 CRUD 里修改，只能走 {@link #changeStatus}。
 */
@Service
public class SupSupplierService {

    private final SupSupplierMapper supplierMapper;
    private final SupQualificationMapper qualificationMapper;
    private final SupStatusLogMapper statusLogMapper;
    private final SeqService seqService;
    /** 解除黑名单是管理动作，需管理态；这里按「当前会话」判定 */
    private final ManageAuthService manageAuthService;
    /**
     * 仅用于删除前的「是否有生效合同」校验。
     * supplier 模块不能依赖 contract 模块（否则与 contract → supplier 形成环），
     * 故此处用只读裸 SQL 查 ctr_contract。全模块仅此一处，勿再扩散。
     */
    private final JdbcTemplate jdbcTemplate;

    public SupSupplierService(SupSupplierMapper supplierMapper,
                              SupQualificationMapper qualificationMapper,
                              SupStatusLogMapper statusLogMapper,
                              SeqService seqService,
                              ManageAuthService manageAuthService,
                              JdbcTemplate jdbcTemplate) {
        this.supplierMapper = supplierMapper;
        this.qualificationMapper = qualificationMapper;
        this.statusLogMapper = statusLogMapper;
        this.seqService = seqService;
        this.manageAuthService = manageAuthService;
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

    // ---------------------------------------------------------------- 准入状态机（S4）

    /**
     * 准入状态流转。顺序很关键：先校验能不能转，再校验转了会不会出问题，最后才落库。
     *
     * <p>白名单见 {@link SupConstants#TRANSITIONS}；<b>PENDING 不能直接进黑名单</b>，
     * 没准入过的供应商谈不上拉黑，直接删掉即可，这条也挡住了「新建即黑名单」的误操作。
     */
    @Transactional
    public void changeStatus(Long id, StatusChangeRequest req) {
        SupSupplier s = getEntity(id);
        String from = s.getStatus();
        String to = req == null || req.getToStatus() == null ? null : req.getToStatus().trim();
        String reason = req == null || req.getReason() == null ? null : req.getReason().trim();

        if (!SupConstants.isStatus(to)) {
            throw BizException.param("目标状态不合法：" + to);
        }
        if (!StringUtils.hasText(reason)) {
            throw BizException.param("状态变更必须填写原因");
        }
        if (reason.length() > 500) {
            throw BizException.param("变更原因不能超过 500 字");
        }
        if (from.equals(to)) {
            throw new BizException(SupConstants.ERR_BAD_TRANSITION,
                    "供应商已处于「" + SupConstants.statusLabel(from) + "」状态，无需变更");
        }
        if (!SupConstants.canTransit(from, to)) {
            throw new BizException(SupConstants.ERR_BAD_TRANSITION,
                    "不允许从「" + SupConstants.statusLabel(from) + "」变更为「"
                            + SupConstants.statusLabel(to) + "」");
        }
        // 准入前置：至少一张未过期的营业执照
        if (SupConstants.STATUS_PENDING.equals(from) && SupConstants.STATUS_QUALIFIED.equals(to)) {
            requireValidLicense(id);
        }
        // 黑名单解除属于管理动作，与「暂停 → 合格」区别对待
        if (SupConstants.STATUS_BLACKLIST.equals(from) && SupConstants.STATUS_SUSPENDED.equals(to)) {
            LoginUser user = UserContext.require();
            if (!manageAuthService.isVerified(user)) {
                throw new BizException(ErrorCode.MANAGE_PWD_REQUIRED, "解除黑名单需要管理密码验证");
            }
        }

        AuditContext.setBefore(JsonUtils.toJsonQuietly(s, 4000));
        AuditContext.setTargetId(id);

        s.setStatus(to);
        // 准入日期只记「首次准入」，暂停后恢复不覆盖，否则合作起始时间会被改写
        if (SupConstants.STATUS_QUALIFIED.equals(to) && s.getEnterDate() == null) {
            s.setEnterDate(LocalDate.now());
        }
        supplierMapper.updateById(s);

        SupStatusLog log = new SupStatusLog();
        log.setSupplierId(id);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setReason(reason);
        log.setOperatorId(UserContext.userId());
        log.setOperatorName(UserContext.realName());
        log.setCreatedAt(LocalDateTime.now());
        statusLogMapper.insert(log);
    }

    /** 流转历史，新的在前（前端时间线从上往下读） */
    public List<StatusLogVo> listStatusLogs(Long id) {
        getEntity(id);
        return statusLogMapper.selectList(new LambdaQueryWrapper<SupStatusLog>()
                        .eq(SupStatusLog::getSupplierId, id)
                        .orderByDesc(SupStatusLog::getId))
                .stream().map(StatusLogVo::of).collect(Collectors.toList());
    }

    /** 准入前置：营业执照必须存在且未过期（无到期日 = 长期有效） */
    private void requireValidLicense(Long supplierId) {
        LocalDate today = LocalDate.now();
        Long valid = qualificationMapper.selectCount(new LambdaQueryWrapper<SupQualification>()
                .eq(SupQualification::getSupplierId, supplierId)
                .eq(SupQualification::getQualType, SupConstants.QUAL_BUSINESS_LICENSE)
                .and(w -> w.isNull(SupQualification::getExpireDate)
                        .or().ge(SupQualification::getExpireDate, today)));
        if (valid == null || valid == 0) {
            throw new BizException(SupConstants.ERR_NO_LICENSE,
                    "准入前必须录入有效的营业执照（已过期或无记录都不行）");
        }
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
