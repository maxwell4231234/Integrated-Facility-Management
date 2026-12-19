package com.company.pm.contract.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.mask.Mask;
import com.company.pm.common.mask.MaskType;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.contract.constant.CtrConstants;
import com.company.pm.contract.dto.query.ContractQuery;
import com.company.pm.contract.dto.request.ContractSaveRequest;
import com.company.pm.contract.dto.request.TerminateRequest;
import com.company.pm.contract.dto.vo.ContractDashStat;
import com.company.pm.contract.dto.vo.ContractVo;
import com.company.pm.contract.dto.vo.DashboardVo;
import com.company.pm.contract.entity.CtrContract;
import com.company.pm.contract.entity.CtrItemRel;
import com.company.pm.contract.excel.ContractExportRow;
import com.company.pm.contract.mapper.CtrContractMapper;
import com.company.pm.contract.mapper.CtrItemRelMapper;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.service.MntItemService;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.service.SupLookupService;
import com.company.pm.system.service.JobLogService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 合同台账。
 *
 * 状态机：ACTIVE 生效中 →（到期日已过）EXPIRED 已到期；任意状态 →（人工）TERMINATED 已终止。
 * 展示状态按 effective_end 与今天实时算，refreshStatus() 负责落库，避免「不点刷新就看不到到期」。
 * 归档：新建（生效）、变更、终止三个动作各生成一次 xlsx 版本；归档失败只记日志，不回滚主业务。
 */
@Service
public class CtrContractService {

    private static final Logger log = LoggerFactory.getLogger(CtrContractService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final CtrContractMapper contractMapper;
    private final CtrItemRelMapper relMapper;
    private final MntItemService itemService;
    private final SeqService seqService;
    private final ArchiveService archiveService;
    private final FileStorageService storageService;
    /** 只读门面：取供应商名称/编码，不直接访问 supplier 的 mapper */
    private final SupLookupService supLookupService;
    private final JobLogService jobLogService;

    public CtrContractService(CtrContractMapper contractMapper, CtrItemRelMapper relMapper,
                              MntItemService itemService, SeqService seqService,
                              ArchiveService archiveService, FileStorageService storageService,
                              SupLookupService supLookupService, JobLogService jobLogService) {
        this.contractMapper = contractMapper;
        this.relMapper = relMapper;
        this.itemService = itemService;
        this.seqService = seqService;
        this.archiveService = archiveService;
        this.storageService = storageService;
        this.supLookupService = supLookupService;
        this.jobLogService = jobLogService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<ContractVo> page(ContractQuery q) {
        Page<CtrContract> p = contractMapper.selectPage(q.toPage(), wrapper(q));
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 导出用：不分页，上限 2000 条（用 Page 而非 last("LIMIT")，把 last 留给排序表达式） */
    public List<CtrContract> listAll(ContractQuery q) {
        return contractMapper.selectPage(new Page<>(1, 2000, false), wrapper(q, true)).getRecords();
    }

    private LambdaQueryWrapper<CtrContract> wrapper(ContractQuery q) {
        return wrapper(q, true);
    }

    /** ordered=false 时不追加 ORDER BY（给 selectCount 用，避免排序表达式进入 count SQL） */
    private LambdaQueryWrapper<CtrContract> wrapper(ContractQuery q, boolean ordered) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<CtrContract> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(CtrContract::getContractNo, kw)
                    .or().like(CtrContract::getName, kw)
                    .or().like(CtrContract::getPartyB, kw)
                    .or().like(CtrContract::getContact, kw));
        }
        w.eq(StringUtils.hasText(q.getType()), CtrContract::getType, q.getType());
        // 按乙方供应商筛选：历史合同 supplier_id 为 null，不会被选中（预期行为）
        w.eq(q.getSupplierId() != null, CtrContract::getSupplierId, q.getSupplierId());

        // 状态按「展示状态」过滤：ACTIVE / EXPIRED 都要排除已终止
        String status = q.getStatus();
        if (CtrConstants.STATUS_TERMINATED.equals(status)) {
            w.eq(CtrContract::getStatus, CtrConstants.STATUS_TERMINATED);
        } else if (CtrConstants.STATUS_EXPIRED.equals(status)) {
            w.ne(CtrContract::getStatus, CtrConstants.STATUS_TERMINATED)
                    .isNotNull(CtrContract::getEffectiveEnd)
                    .lt(CtrContract::getEffectiveEnd, today);
        } else if (CtrConstants.STATUS_ACTIVE.equals(status)) {
            w.ne(CtrContract::getStatus, CtrConstants.STATUS_TERMINATED)
                    .and(x -> x.isNull(CtrContract::getEffectiveEnd)
                            .or().ge(CtrContract::getEffectiveEnd, today));
        }

        if (q.getExpiringDays() != null && q.getExpiringDays() > 0) {
            w.ne(CtrContract::getStatus, CtrConstants.STATUS_TERMINATED)
                    .isNotNull(CtrContract::getEffectiveEnd)
                    .between(CtrContract::getEffectiveEnd, today, today.plusDays(q.getExpiringDays()));
        }

        w.ge(q.getStartFrom() != null, CtrContract::getEffectiveStart, q.getStartFrom());
        w.le(q.getStartTo() != null, CtrContract::getEffectiveStart, q.getStartTo());
        w.ge(q.getEndFrom() != null, CtrContract::getEffectiveEnd, q.getEndFrom());
        w.le(q.getEndTo() != null, CtrContract::getEffectiveEnd, q.getEndTo());

        if (ordered) {
            // 快到期的排前面，长期有效（无到期日）排最后。
            // H2/MySQL 的 ASC 都把 NULL 排最前，与业务期望相反，所以用 CASE 显式把 NULL 压到末尾
            w.last("ORDER BY CASE WHEN effective_end IS NULL THEN 1 ELSE 0 END, "
                    + "effective_end ASC, id DESC");
        }
        return w;
    }

    public CtrContract getEntity(Long id) {
        CtrContract c = contractMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("合同不存在或已删除");
        }
        return c;
    }

    public ContractVo get(Long id) {
        return toVos(List.of(getEntity(id))).get(0);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(ContractSaveRequest req) {
        String no = StringUtils.hasText(req.getContractNo()) ? req.getContractNo().trim() : nextContractNo();
        checkNoUnique(no, null);
        validate(req);
        CtrContract c = new CtrContract();
        apply(c, req, resolveSupplier(req.getSupplierId(), null));
        c.setContractNo(no);
        c.setStatus(CtrConstants.calcStatus(CtrConstants.STATUS_ACTIVE, c.getEffectiveEnd(), LocalDate.now()));
        contractMapper.insert(c);
        AuditContext.setTargetId(c.getId());
        saveItemsInternal(c, req.getItemIds());
        AuditContext.setAfter(auditSnapshot(c));
        archiveQuietly(c.getId(), "create");
        return c.getId();
    }

    @Transactional
    public void update(Long id, ContractSaveRequest req) {
        CtrContract c = getEntity(id);
        if (CtrConstants.STATUS_TERMINATED.equals(c.getStatus())) {
            throw BizException.conflict("合同已终止，不能再编辑；如需继续执行请新建合同");
        }
        String no = StringUtils.hasText(req.getContractNo()) ? req.getContractNo().trim() : c.getContractNo();
        checkNoUnique(no, id);
        validate(req);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(c)).get(0), 4000));
        AuditContext.setTargetId(id);
        String oldNo = c.getContractNo();
        LocalDate oldStart = c.getEffectiveStart();
        LocalDate oldEnd = c.getEffectiveEnd();
        apply(c, req, resolveSupplier(req.getSupplierId(), c.getSupplierId()));
        c.setContractNo(no);
        c.setStatus(CtrConstants.calcStatus(c.getStatus(), c.getEffectiveEnd(), LocalDate.now()));
        RowGuard.updated(contractMapper.updateById(c), "合同已被他人修改，请刷新后重试");
        if (req.getItemIds() != null) {
            saveItemsInternal(c, req.getItemIds());
        } else if (!Objects.equals(oldNo, no) || !Objects.equals(oldStart, c.getEffectiveStart())
                || !Objects.equals(oldEnd, c.getEffectiveEnd())) {
            // 未传 itemIds 表示关联不变，但合同号/区间变了：仍要对现有项目重跑互斥校验并刷新反写
            Set<Long> current = new LinkedHashSet<>(itemIdsOf(id));
            if (!current.isEmpty()) {
                lockItems(current);
                checkItemConflict(c, current);
                for (Long itemId : current) {
                    refreshItemContract(itemId);
                }
            }
        }
        AuditContext.setAfter(auditSnapshot(c));
        archiveQuietly(id, "update");
    }

    @Transactional
    public void delete(Long id) {
        CtrContract c = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(c)).get(0), 4000));
        AuditContext.setTargetId(id);
        List<Long> affected = itemIdsOf(id);
        relMapper.deleteByContract(id);
        // 只删台账：扫描件按内容 MD5 共享，物理文件交给 FileGcService 回收
        contractMapper.deleteById(id);
        // 删后按剩余未终止合同重算反写（有接续合同则恢复显示，没有则清空）
        for (Long itemId : affected) {
            refreshItemContract(itemId);
        }
    }

    /**
     * 终止：必须填原因，记录终止日期，并清空关联项目的合同反写（项目不再有有效合同）。
     * 已终止的合同不允许重复终止。
     */
    @Transactional
    public Map<String, Object> terminate(Long id, TerminateRequest req) {
        CtrContract c = getEntity(id);
        if (CtrConstants.STATUS_TERMINATED.equals(c.getStatus())) {
            throw BizException.conflict("该合同已经终止过了");
        }
        LocalDate terminateDate = req.getTerminateDate() == null ? LocalDate.now() : req.getTerminateDate();
        LocalDate today = LocalDate.now();
        if (terminateDate.isAfter(today)) {
            throw BizException.param("终止日期不能晚于今天");
        }
        if (c.getEffectiveStart() != null && terminateDate.isBefore(c.getEffectiveStart())) {
            throw BizException.param("终止日期不能早于合同生效日期 " + c.getEffectiveStart());
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(c)).get(0), 4000));
        AuditContext.setTargetId(id);
        c.setStatus(CtrConstants.STATUS_TERMINATED);
        c.setTerminateDate(terminateDate);
        c.setTerminateReason(req.getReason().trim());
        RowGuard.updated(contractMapper.updateById(c), "合同已被他人修改，请刷新后重试");
        for (Long itemId : itemIdsOf(id)) {
            refreshItemContract(itemId);
        }
        AuditContext.setAfter(auditSnapshot(c));
        String archived = archiveQuietly(id, "terminate");
        Map<String, Object> ret = new HashMap<>();
        ret.put("status", c.getStatus());
        ret.put("statusLabel", CtrConstants.statusLabel(c.getStatus()));
        ret.put("terminateDate", c.getTerminateDate());
        ret.put("archived", archived);
        return ret;
    }

    /** 批量刷新到期状态：跨过到期日的置 EXPIRED，到期日改回将来的恢复 ACTIVE；返回变更数 */
    @Transactional
    public Map<String, Object> refreshStatus() {
        LocalDate today = LocalDate.now();
        List<Long> expired = contractMapper.selectExpiredIds(today);
        if (!expired.isEmpty()) {
            contractMapper.update(null, new LambdaUpdateWrapper<CtrContract>()
                    .in(CtrContract::getId, expired)
                    .set(CtrContract::getStatus, CtrConstants.STATUS_EXPIRED));
        }
        List<Long> revived = contractMapper.selectRevivedIds(today);
        if (!revived.isEmpty()) {
            contractMapper.update(null, new LambdaUpdateWrapper<CtrContract>()
                    .in(CtrContract::getId, revived)
                    .set(CtrContract::getStatus, CtrConstants.STATUS_ACTIVE));
        }
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("today", today);
        ret.put("expired", expired.size());
        ret.put("revived", revived.size());
        ret.put("changed", expired.size() + revived.size());
        ret.put("message", expired.isEmpty() && revived.isEmpty()
                ? "状态已是最新，没有需要刷新的合同"
                : "已置到期 " + expired.size() + " 份，恢复生效 " + revived.size() + " 份");
        return ret;
    }

    /**
     * 即将到期清单（days 缺省 90 天），按到期日升序。
     * days 允许 0~{@value CtrConstants#EXPIRING_MAX_DAYS}，超界返回 1001（避免 plusDays 溢出/全表扫描）；
     * 单次最多返回 {@value CtrConstants#EXPIRING_MAX_ROWS} 条。
     */
    public List<ContractVo> expiring(Integer days) {
        int d;
        if (days == null) {
            d = CtrConstants.DEFAULT_EXPIRY_DAYS;
        } else if (days < 0 || days > CtrConstants.EXPIRING_MAX_DAYS) {
            throw BizException.param("到期提醒天数应在 0-" + CtrConstants.EXPIRING_MAX_DAYS + " 之间");
        } else {
            d = days;
        }
        LocalDate today = LocalDate.now();
        List<CtrContract> list = contractMapper.selectExpiring(today, today.plusDays(d),
                CtrConstants.EXPIRING_MAX_ROWS);
        return toVos(list);
    }

    // ---------------------------------------------------------------- 维保项目关联

    public List<Map<String, Object>> items(Long contractId) {
        getEntity(contractId);
        Map<Long, String> names = itemNameMap();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Long itemId : itemIdsOf(contractId)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("itemId", itemId);
            m.put("itemName", names.getOrDefault(itemId, "项目#" + itemId));
            list.add(m);
        }
        return list;
    }

    /**
     * 整单重挂关联。校验「一个项目同一时间只允许一份有效合同」：
     * 与该项目已有的其他合同比较生效区间，重叠且未终止即拒绝。
     */
    @Transactional
    public Map<String, Object> saveItems(Long contractId, List<Long> itemIds) {
        CtrContract c = getEntity(contractId);
        if (CtrConstants.STATUS_TERMINATED.equals(c.getStatus())) {
            throw BizException.conflict("合同已终止，不能再关联维保项目");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(items(contractId), 4000));
        AuditContext.setTargetId(contractId);
        int before = itemIdsOf(contractId).size();
        saveItemsInternal(c, itemIds);
        archiveQuietly(contractId, "relate");
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("itemIds", itemIdsOf(contractId));
        ret.put("itemCount", itemIdsOf(contractId).size());
        ret.put("before", before);
        ret.put("message", "已关联 " + itemIdsOf(contractId).size() + " 个维保项目");
        return ret;
    }

    /**
     * 保存关联：物理删旧行 → 插入新行 → 反写 mnt_item 的 contract_no / contract_start / contract_end。
     * itemIds = null 表示不改关联。
     */
    private void saveItemsInternal(CtrContract c, List<Long> itemIds) {
        if (itemIds == null) {
            return;
        }
        Set<Long> wanted = new LinkedHashSet<>();
        for (Long id : itemIds) {
            if (id != null) {
                wanted.add(id);
            }
        }
        Set<Long> olds = new HashSet<>(itemIdsOf(c.getId()));

        if (!wanted.isEmpty()) {
            // 先校验 itemId 存在并锁行（按 id 升序），再查互斥：并发给同一项目挂不同合同只有一个能成
            lockItems(wanted);
            checkItemConflict(c, wanted);
        }

        relMapper.deleteByContract(c.getId());
        for (Long itemId : wanted) {
            CtrItemRel rel = new CtrItemRel();
            rel.setContractId(c.getId());
            rel.setItemId(itemId);
            relMapper.insert(rel);
        }
        // 受影响项目（移除的 + 新挂的）统一按剩余未终止合同重算反写：
        // 有接续合同恢复显示另一份，没有则清空；合同号/区间变化也在这里同步
        Set<Long> affected = new LinkedHashSet<>(olds);
        affected.addAll(wanted);
        for (Long itemId : affected) {
            refreshItemContract(itemId);
        }
    }

    /**
     * 重算单个维保项目的合同反写：在 ctr_item_rel 里找该项目关联的未终止合同，
     * 取「生效起始日最新」的一份（同日取 id 大的）；一份都没有则清空三个字段。
     * 不再依赖调用方传入的合同号做匹配，删除/终止/更新后都能收敛到一致状态。
     */
    private void refreshItemContract(Long itemId) {
        if (itemId == null) {
            return;
        }
        List<CtrItemRel> rels = relMapper.selectList(new LambdaQueryWrapper<CtrItemRel>()
                .eq(CtrItemRel::getItemId, itemId));
        CtrContract best = null;
        if (!rels.isEmpty()) {
            List<Long> contractIds = rels.stream().map(CtrItemRel::getContractId)
                    .filter(Objects::nonNull).distinct().collect(Collectors.toList());
            if (!contractIds.isEmpty()) {
                for (CtrContract candidate : contractMapper.selectByIdsIgnoreScope(contractIds)) {
                    if (CtrConstants.STATUS_TERMINATED.equals(candidate.getStatus())) {
                        continue;
                    }
                    if (best == null || isNewerContract(candidate, best)) {
                        best = candidate;
                    }
                }
            }
        }
        if (best == null) {
            itemService.syncContract(itemId, null, null, null);
        } else {
            itemService.syncContract(itemId, best.getContractNo(),
                    best.getEffectiveStart(), best.getEffectiveEnd());
        }
    }

    private boolean isNewerContract(CtrContract a, CtrContract b) {
        LocalDate sa = a.getEffectiveStart();
        LocalDate sb = b.getEffectiveStart();
        if (sa == null && sb != null) {
            return false;
        }
        if (sa != null && sb == null) {
            return true;
        }
        if (sa != null && sb != null && !sa.equals(sb)) {
            return sa.isAfter(sb);
        }
        return a.getId() != null && b.getId() != null && a.getId() > b.getId();
    }

    /** 校验并锁定维保项目行；不存在的 itemId 直接 1001，不产生任何关联写入 */
    private void lockItems(Collection<Long> itemIds) {
        List<Long> locked = itemService.lockExistingItems(itemIds);
        Set<Long> exists = new HashSet<>(locked);
        Set<Long> missing = new LinkedHashSet<>();
        for (Long id : itemIds) {
            if (id != null && !exists.contains(id)) {
                missing.add(id);
            }
        }
        if (!missing.isEmpty()) {
            throw BizException.param("维保项目不存在或已删除：" + missing);
        }
    }

    private void checkItemConflict(CtrContract c, Set<Long> itemIds) {
        // 这些项目已被哪些合同关联
        List<CtrItemRel> rels = relMapper.selectList(new LambdaQueryWrapper<CtrItemRel>()
                .in(CtrItemRel::getItemId, itemIds)
                .ne(CtrItemRel::getContractId, c.getId()));
        if (rels.isEmpty()) {
            return;
        }
        Set<Long> otherIds = rels.stream().map(CtrItemRel::getContractId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (otherIds.isEmpty()) {
            return;
        }
        // 忽略数据范围取合同：受限角色（SELF/DEPT）也必须能发现其他部门/用户合同造成的互斥
        List<CtrContract> others = contractMapper.selectByIdsIgnoreScope(otherIds);
        Map<Long, String> names = itemNameMap();
        for (CtrItemRel r : rels) {
            CtrContract other = others.stream()
                    .filter(x -> Objects.equals(x.getId(), r.getContractId()))
                    .findFirst().orElse(null);
            if (other == null || CtrConstants.STATUS_TERMINATED.equals(other.getStatus())) {
                continue;
            }
            if (CtrConstants.overlap(c.getEffectiveStart(), c.getEffectiveEnd(),
                    other.getEffectiveStart(), other.getEffectiveEnd())) {
                // 冲突提示用通用文案，不暴露对方合同编号（可能属于别的部门/用户）
                throw BizException.conflict("维保项目「" + names.getOrDefault(r.getItemId(), "项目#" + r.getItemId())
                        + "」与该项目已有有效合同时间重叠，一个项目同一时间只能有一份有效合同");
            }
        }
    }

    private List<Long> itemIdsOf(Long contractId) {
        return relMapper.selectList(new LambdaQueryWrapper<CtrItemRel>()
                        .eq(CtrItemRel::getContractId, contractId)
                        .orderByAsc(CtrItemRel::getItemId))
                .stream().map(CtrItemRel::getItemId).collect(Collectors.toList());
    }

    private Map<Long, String> itemNameMap() {
        Map<Long, String> map = new LinkedHashMap<>();
        try {
            for (Map<String, Object> o : itemService.options()) {
                Object id = o.get("id");
                if (id != null) {
                    map.put(Long.valueOf(String.valueOf(id)), String.valueOf(o.getOrDefault("name", "")));
                }
            }
        } catch (Exception e) {
            log.warn("读取维保项目选项失败：{}", e.getMessage());
        }
        return map;
    }

    // ---------------------------------------------------------------- 扫描件

    @Transactional
    public ContractVo uploadFile(Long id, MultipartFile file) {
        CtrContract c = getEntity(id);
        if (CtrConstants.STATUS_TERMINATED.equals(c.getStatus())) {
            throw BizException.conflict("已终止合同不能修改扫描件");
        }
        StoredFile stored = storageService.store(file, CtrConstants.MODULE, "contract");
        AuditContext.setBefore("{\"fileName\":\"" + (c.getFileName() == null ? "" : c.getFileName()) + "\"}");
        AuditContext.setTargetId(id);
        // 直接覆盖台账指针；旧文件无引用后由 FileGcService 回收（同 MD5 同路径时不能物理删）
        c.setFilePath(stored.getRelPath());
        c.setFileName(stored.getOriginalName());
        RowGuard.updated(contractMapper.updateById(c), "合同已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(c));
        return toVos(List.of(c)).get(0);
    }

    @Transactional
    public void deleteFile(Long id) {
        CtrContract c = getEntity(id);
        if (CtrConstants.STATUS_TERMINATED.equals(c.getStatus())) {
            throw BizException.conflict("已终止合同不能修改扫描件");
        }
        AuditContext.setTargetId(id);
        // 只清空台账指针；物理文件交给 FileGcService 回收
        RowGuard.updated(contractMapper.update(null, new LambdaUpdateWrapper<CtrContract>()
                .eq(CtrContract::getId, id)
                .set(CtrContract::getFilePath, null)
                .set(CtrContract::getFileName, null)), "合同已被他人修改，请刷新后重试");
        AuditContext.setAfter("{\"id\":" + id + ",\"fileName\":null}");
    }

    public CtrContract fileOwner(Long id) {
        CtrContract c = getEntity(id);
        if (!StringUtils.hasText(c.getFilePath())) {
            throw BizException.notFound("该合同还没有上传扫描件");
        }
        return c;
    }

    // ---------------------------------------------------------------- 概览

    public DashboardVo dashboard() {
        LocalDate today = LocalDate.now();
        ContractDashStat s = contractMapper.selectDashStat(today,
                today.plusDays(90), today.plusDays(30), today.plusDays(7));
        if (s == null) {
            s = new ContractDashStat();
        }
        DashboardVo vo = new DashboardVo();
        vo.setTotal(nvl(s.getTotal()));
        vo.setActive(nvl(s.getActive()));
        vo.setExpired(nvl(s.getExpired()));
        vo.setTerminated(nvl(s.getTerminated()));
        vo.setExpiring(nvl(s.getExpiring90()));
        vo.setAmountTotal(nvl(s.getAmountTotal()));
        vo.setActiveAmount(nvl(s.getActiveAmount()));

        // 到期档位：90 / 30 / 7 天，与 CtrConstants.EXPIRY_BUCKETS 顺序一致
        long[] bucketCount = {nvl(s.getExpiring90()), nvl(s.getExpiring30()), nvl(s.getExpiring7())};
        for (int i = 0; i < CtrConstants.EXPIRY_BUCKETS.length; i++) {
            int d = CtrConstants.EXPIRY_BUCKETS[i];
            vo.getBuckets().add(new DashboardVo.Bucket(d, d + " 天内到期", bucketCount[i]));
        }

        // 按类型统计：固定三类顺序，未知类型排后（数量为 0 的类型也返回，口径含全部状态）
        Map<String, DashboardVo.TypeStat> typeMap = new LinkedHashMap<>();
        for (String code : CtrConstants.TYPES.keySet()) {
            typeMap.put(code, new DashboardVo.TypeStat(code, CtrConstants.typeLabel(code), 0, BigDecimal.ZERO));
        }
        for (DashboardVo.TypeStat ts : contractMapper.selectTypeStats()) {
            String code = ts.getType() == null ? "" : ts.getType();
            DashboardVo.TypeStat target = typeMap.get(code);
            if (target != null) {
                target.setCount(nvl(ts.getCount()));
                target.setAmount(nvl(ts.getAmount()));
            } else {
                typeMap.put(code, new DashboardVo.TypeStat(code, CtrConstants.typeLabel(code),
                        nvl(ts.getCount()), nvl(ts.getAmount())));
            }
        }
        vo.setByType(new ArrayList<>(typeMap.values()));

        // 即将到期 Top20：复用到期清单 SQL，不再经 expiring().stream().limit(20) 二次查询
        vo.setExpiringList(toVos(contractMapper.selectExpiring(today,
                today.plusDays(CtrConstants.DEFAULT_EXPIRY_DAYS), 20)));
        return vo;
    }

    // ---------------------------------------------------------------- 导出 / 归档

    public void export(ContractQuery q, HttpServletResponse response) {
        long total = contractMapper.selectCount(wrapper(q, false));
        List<ContractExportRow> rows = buildRows(listAll(q));
        // 只序列化一次：响应输出与归档文件复用同一份 xlsx 字节（S6-06）
        byte[] bytes = ExcelHelper.toBytes("合同台账", ContractExportRow.class, rows);
        if (total > rows.size()) {
            // 导出上限 2000 条：超出时用响应头告知总数，前端 download() 统一提示缩小筛选范围
            response.setHeader("X-Export-Truncated", "true");
            response.setHeader("X-Export-Total", String.valueOf(total));
            response.setHeader("Access-Control-Expose-Headers",
                    "Content-Disposition, X-Export-Truncated, X-Export-Total");
        }
        ExcelHelper.write(response, "合同台账", bytes);
        try {
            archive(rows, bytes, "export", 0L);
        } catch (Exception e) {
            log.warn("合同导出归档失败：{}", e.getMessage());
            recordArchiveFailure("export", 0L, e);
        }
    }

    public List<ContractExportRow> buildRows(List<CtrContract> list) {
        Map<Long, List<String>> itemNames = itemNamesOf(list.stream().map(CtrContract::getId).collect(Collectors.toList()));
        LocalDate today = LocalDate.now();
        List<ContractExportRow> rows = new ArrayList<>();
        int no = 0;
        for (CtrContract c : list) {
            ContractExportRow r = new ContractExportRow();
            String st = CtrConstants.calcStatus(c.getStatus(), c.getEffectiveEnd(), today);
            Integer left = CtrConstants.daysLeft(c.getEffectiveEnd(), today);
            r.setNo(++no);
            r.setContractNo(c.getContractNo());
            r.setName(c.getName());
            r.setPartyB(nvl(c.getPartyB()));
            r.setType(CtrConstants.typeLabel(c.getType()));
            r.setSignDate(c.getSignDate() == null ? "/" : c.getSignDate().format(DAY));
            r.setEffectiveStart(c.getEffectiveStart() == null ? "/" : c.getEffectiveStart().format(DAY));
            r.setEffectiveEnd(c.getEffectiveEnd() == null ? "长期" : c.getEffectiveEnd().format(DAY));
            // 导出走 EasyExcel，不经过 Jackson 的脱敏序列化器，必须在这里单独判一次，
            // 否则会出现「列表看不到金额、一导出全在里面」
            r.setAmount(Mask.amountCell("contract", c.getAmount(), "***"));
            r.setPayMethod(CtrConstants.payMethodLabel(c.getPayMethod()));
            r.setContact(Mask.textCell("contract", MaskType.NAME, c.getContact(), "/"));
            r.setPhone(Mask.textCell("contract", MaskType.PHONE, c.getPhone(), "/"));
            r.setStatus(CtrConstants.statusLabel(st));
            r.setDaysLeft(left == null ? "长期" : (left >= 0 ? left + " 天" : "已过期 " + (-left) + " 天"));
            List<String> names = itemNames.getOrDefault(c.getId(), List.of());
            r.setItems(names.isEmpty() ? "/" : String.join("、", names));
            r.setRemark(StringUtils.hasText(c.getRemark()) ? c.getRemark() : "/");
            rows.add(r);
        }
        return rows;
    }

    private Map<Long, List<String>> itemNamesOf(List<Long> contractIds) {
        Map<Long, List<String>> map = new HashMap<>();
        if (contractIds == null || contractIds.isEmpty()) {
            return map;
        }
        Map<Long, String> names = itemNameMap();
        for (Map.Entry<Long, List<CtrItemRel>> e : relMap(contractIds).entrySet()) {
            for (CtrItemRel r : e.getValue()) {
                map.computeIfAbsent(e.getKey(), k -> new ArrayList<>())
                        .add(names.getOrDefault(r.getItemId(), "项目#" + r.getItemId()));
            }
        }
        return map;
    }

    /** 一次性把多份合同的关联查出来，避免列表 N+1 */
    private Map<Long, List<CtrItemRel>> relMap(List<Long> contractIds) {
        Map<Long, List<CtrItemRel>> map = new HashMap<>();
        if (contractIds == null || contractIds.isEmpty()) {
            return map;
        }
        for (CtrItemRel r : relMapper.selectList(new LambdaQueryWrapper<CtrItemRel>()
                .in(CtrItemRel::getContractId, contractIds)
                .orderByAsc(CtrItemRel::getItemId))) {
            map.computeIfAbsent(r.getContractId(), k -> new ArrayList<>()).add(r);
        }
        return map;
    }

    /** 单合同归档（生效 / 变更 / 终止）。失败记任务日志，不回滚业务 */
    private String archiveQuietly(Long contractId, String trigger) {
        try {
            CtrContract c = contractMapper.selectById(contractId);
            if (c == null) {
                return null;
            }
            return archive(buildRows(List.of(c)), trigger, contractId);
        } catch (Exception e) {
            log.warn("合同归档失败 id={} trigger={}：{}", contractId, trigger, e.getMessage());
            recordArchiveFailure(trigger, contractId, e);
            return null;
        }
    }

    private void recordArchiveFailure(String trigger, Long contractId, Exception e) {
        try {
            jobLogService.recordFailure("contract-archive", trigger,
                    "module=contract objectType=ctr_contract objectId=" + contractId
                            + " trigger=" + trigger + " error=" + e.getMessage());
        } catch (Exception logErr) {
            log.warn("写归档失败任务日志失败：{}", logErr.getMessage());
        }
    }

    /** objectId 传业务主键（单合同=合同 id；导出=0），版本按对象递增 */
    private String archive(List<ContractExportRow> rows, String trigger, Long objectId) {
        return archive(rows, ExcelHelper.toBytes("合同台账", ContractExportRow.class, rows), trigger, objectId);
    }

    /** 归档已序列化好的 xlsx 字节（导出时复用响应字节，避免二次序列化） */
    private String archive(List<ContractExportRow> rows, byte[] xlsx, String trigger, Long objectId) {
        String name = rows.isEmpty() ? "合同台账"
                : safe(rows.get(0).getContractNo()) + "_" + safe(rows.get(0).getName());
        String moduleCode = ModuleCode.CONTRACT.getCode();
        long oid = objectId == null ? 0L : objectId;
        int versionNo = archiveService.nextVersionNo(moduleCode, "ctr_contract", oid);
        var result = archiveService.archive(new ArchiveCommand()
                .setModuleCode(moduleCode)
                .setObjectType("ctr_contract")
                .setObjectId(oid)
                .setVersionNo(versionNo)
                .setFileName(name)
                .setExt("xlsx")
                .setContent(xlsx)
                .setTriggerType(trigger));
        return result == null ? null : result.getFileName();
    }

    /** 审计 after 快照：操作后状态与关键字段 */
    private String auditSnapshot(CtrContract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("contractNo", c.getContractNo());
        m.put("name", c.getName());
        m.put("status", c.getStatus());
        m.put("effectiveStart", c.getEffectiveStart() == null ? null : c.getEffectiveStart().toString());
        m.put("effectiveEnd", c.getEffectiveEnd() == null ? null : c.getEffectiveEnd().toString());
        m.put("fileName", c.getFileName());
        m.put("terminateDate", c.getTerminateDate() == null ? null : c.getTerminateDate().toString());
        return JsonUtils.toJsonQuietly(m, 4000);
    }

    // ---------------------------------------------------------------- 内部

    private void validate(ContractSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("合同名称不能为空");
        }
        if (req.getEffectiveStart() != null && req.getEffectiveEnd() != null
                && req.getEffectiveStart().isAfter(req.getEffectiveEnd())) {
            throw BizException.param("生效日期不能晚于到期日期");
        }
        if (req.getAmount() != null && req.getAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw BizException.param("合同金额不能为负数");
        }
        if (StringUtils.hasText(req.getType()) && !CtrConstants.isType(req.getType())) {
            throw BizException.param("合同类型不合法：" + req.getType());
        }
        if (StringUtils.hasText(req.getPayMethod()) && !CtrConstants.PAY_METHODS.containsKey(req.getPayMethod())) {
            throw BizException.param("付款方式不合法：" + req.getPayMethod());
        }
    }

    /**
     * 解析乙方供应商。传 null 表示用手填的 partyB（兼容历史合同）。
     *
     * <p>只在「新选或换供应商」时拦黑名单：已有合同若挂的供应商后来被拉黑，
     * 编辑其它字段不应该被卡住，否则老合同就没法改了。
     */
    private SupOption resolveSupplier(Long supplierId, Long currentSupplierId) {
        if (supplierId == null) {
            return null;
        }
        SupOption opt = supLookupService.get(supplierId);
        if (opt == null) {
            throw BizException.param("乙方供应商不存在或已删除，请重新选择");
        }
        boolean changed = !supplierId.equals(currentSupplierId);
        if (changed && SupConstants.STATUS_BLACKLIST.equals(opt.getStatus())) {
            throw BizException.conflict("供应商「" + opt.getName() + "」已列入黑名单，不能关联新合同");
        }
        return opt;
    }

    private void apply(CtrContract c, ContractSaveRequest req, SupOption supplier) {
        c.setName(req.getName().trim());
        // 选了供应商就以主档名称为准（D6）；否则用前端手填值
        c.setPartyB(supplier != null ? supplier.getName() : req.getPartyB());
        c.setSupplierId(supplier != null ? supplier.getId() : null);
        c.setType(CtrConstants.isType(req.getType()) ? req.getType() : CtrConstants.TYPE_SERVICE);
        c.setSignDate(req.getSignDate());
        c.setEffectiveStart(req.getEffectiveStart());
        c.setEffectiveEnd(req.getEffectiveEnd());
        c.setAmount(req.getAmount() == null ? BigDecimal.ZERO : req.getAmount());
        c.setPayMethod(req.getPayMethod());
        c.setContact(req.getContact());
        c.setPhone(req.getPhone());
        c.setRemark(req.getRemark());
    }

    /** 编号唯一性：含已删除合同（软删行仍占唯一键，编号不可复用） */
    private void checkNoUnique(String no, Long excludeId) {
        long cnt = contractMapper.countByNo(no, excludeId == null ? -1L : excludeId);
        if (cnt > 0) {
            throw BizException.conflict("合同编号 " + no + " 已存在（含已删除合同，编号不可复用）");
        }
    }

    /** 编号：HT-2026-001。key 带年份且固定取 1 月 1 日，保证按年递增不跨日重置 */
    public String nextContractNo() {
        int year = LocalDate.now().getYear();
        long seq = seqService.next("ctr_contract_no:" + year, LocalDate.of(year, 1, 1));
        return String.format("HT-%d-%03d", year, seq);
    }

    public List<ContractVo> toVos(List<CtrContract> list) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        LocalDate today = LocalDate.now();
        List<Long> ids = list.stream().map(CtrContract::getId).collect(Collectors.toList());
        Map<Long, List<String>> itemNames = itemNamesOf(ids);
        Map<Long, List<CtrItemRel>> rels = relMap(ids);
        Map<Long, SupOption> supMap = supLookupService.optionMapOf(
                list.stream().map(CtrContract::getSupplierId).filter(Objects::nonNull).toList());
        List<ContractVo> vos = new ArrayList<>();
        for (CtrContract c : list) {
            String st = CtrConstants.calcStatus(c.getStatus(), c.getEffectiveEnd(), today);
            Integer left = CtrConstants.daysLeft(c.getEffectiveEnd(), today);
            ContractVo vo = new ContractVo();
            vo.setId(c.getId());
            vo.setContractNo(c.getContractNo());
            vo.setName(c.getName());
            vo.setPartyB(c.getPartyB());
            vo.setSupplierId(c.getSupplierId());
            SupOption sup = c.getSupplierId() == null ? null : supMap.get(c.getSupplierId());
            if (sup != null) {
                vo.setSupplierCode(sup.getCode());
                vo.setSupplierName(sup.getName());
            }
            vo.setType(c.getType());
            vo.setTypeLabel(CtrConstants.typeLabel(c.getType()));
            vo.setSignDate(c.getSignDate());
            vo.setEffectiveStart(c.getEffectiveStart());
            vo.setEffectiveEnd(c.getEffectiveEnd());
            vo.setEffectiveLabel(CtrConstants.rangeLabel(c.getEffectiveStart(), c.getEffectiveEnd()));
            vo.setAmount(c.getAmount());
            vo.setPayMethod(c.getPayMethod());
            vo.setPayMethodLabel(CtrConstants.payMethodLabel(c.getPayMethod()));
            vo.setContact(c.getContact());
            vo.setPhone(c.getPhone());
            vo.setStatus(st);
            vo.setStatusLabel(CtrConstants.statusLabel(st));
            vo.setDaysLeft(left);
            vo.setExpiring(CtrConstants.STATUS_ACTIVE.equals(st)
                    && CtrConstants.expiring(c.getEffectiveEnd(), today, CtrConstants.DEFAULT_EXPIRY_DAYS));
            vo.setTerminateDate(c.getTerminateDate());
            vo.setTerminateReason(c.getTerminateReason());
            vo.setRemark(c.getRemark());
            vo.setCreatedAt(c.getCreatedAt());
            vo.setFileName(c.getFileName());
            vo.setHasFile(StringUtils.hasText(c.getFilePath()));
            List<String> names = itemNames.getOrDefault(c.getId(), List.of());
            vo.setItemNames(names);
            vo.setItemCount(names.size());
            vo.setItemIds(rels.getOrDefault(c.getId(), List.of()).stream()
                    .map(CtrItemRel::getItemId).collect(Collectors.toList()));
            vos.add(vo);
        }
        return vos;
    }

    private static String nvl(String s) {
        return StringUtils.hasText(s) ? s : "/";
    }

    private static long nvl(Long v) {
        return v == null ? 0L : v;
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String safe(String s) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        return s.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }

    /** 供关联校验复用：按 id 取项目名（不抛异常） */
    public String itemName(Long itemId) {
        try {
            MntItem item = itemService.getEntity(itemId);
            return item.getName();
        } catch (Exception e) {
            return "项目#" + itemId;
        }
    }

    /** 排序辅助：按到期日升序，null 最后 */
    public static Comparator<CtrContract> byEnd() {
        return Comparator.comparing(CtrContract::getEffectiveEnd,
                Comparator.nullsLast(Comparator.naturalOrder()));
    }
}
