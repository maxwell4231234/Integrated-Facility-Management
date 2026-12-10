package com.company.pm.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.query.AssetQuery;
import com.company.pm.equipment.dto.request.AssetSaveRequest;
import com.company.pm.equipment.dto.request.MoveRequest;
import com.company.pm.equipment.dto.request.ParamRow;
import com.company.pm.equipment.dto.request.StatusChangeRequest;
import com.company.pm.equipment.dto.vo.AssetDetailVo;
import com.company.pm.equipment.dto.vo.AssetStatsVo;
import com.company.pm.equipment.dto.vo.AssetVo;
import com.company.pm.equipment.dto.vo.AttachVo;
import com.company.pm.equipment.dto.vo.LogVo;
import com.company.pm.equipment.dto.vo.MntRefVo;
import com.company.pm.equipment.dto.vo.ParamVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpAttach;
import com.company.pm.equipment.entity.EqpCategory;
import com.company.pm.equipment.entity.EqpLocation;
import com.company.pm.equipment.entity.EqpLog;
import com.company.pm.equipment.entity.EqpParam;
import com.company.pm.equipment.excel.AssetExportRow;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.company.pm.equipment.mapper.EqpAttachMapper;
import com.company.pm.equipment.mapper.EqpCategoryMapper;
import com.company.pm.equipment.mapper.EqpLocationMapper;
import com.company.pm.equipment.mapper.EqpLogMapper;
import com.company.pm.equipment.mapper.EqpParamMapper;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.mapper.MntItemMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 设备台账主服务：一物一码，负责建档、改档、状态流转、调拨、统计与导出。
 *
 * <p>与维保的边界：设备是主数据，维保项目通过 {@code mnt_item.eqp_id} 挂设备；
 * 设备的「最近实施 / 下次计划」一律从 {@code mnt_work} 现算，不在设备表冗余存储，
 * 避免两边双写打架。
 */
@Service
public class EqpAssetService {

    private static final Logger log = LoggerFactory.getLogger(EqpAssetService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final EqpAssetMapper assetMapper;
    private final EqpCategoryMapper categoryMapper;
    private final EqpLocationMapper locationMapper;
    private final EqpParamMapper paramMapper;
    private final EqpLogMapper logMapper;
    private final EqpAttachMapper attachMapper;
    private final MntItemMapper mntItemMapper;
    private final EqpCategoryService categoryService;
    private final EqpLocationService locationService;

    public EqpAssetService(EqpAssetMapper assetMapper, EqpCategoryMapper categoryMapper,
                           EqpLocationMapper locationMapper, EqpParamMapper paramMapper,
                           EqpLogMapper logMapper, EqpAttachMapper attachMapper,
                           MntItemMapper mntItemMapper, EqpCategoryService categoryService,
                           EqpLocationService locationService) {
        this.assetMapper = assetMapper;
        this.categoryMapper = categoryMapper;
        this.locationMapper = locationMapper;
        this.paramMapper = paramMapper;
        this.logMapper = logMapper;
        this.attachMapper = attachMapper;
        this.mntItemMapper = mntItemMapper;
        this.categoryService = categoryService;
        this.locationService = locationService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<AssetVo> page(AssetQuery q) {
        Page<EqpAsset> p = assetMapper.selectPage(q.toPage(), wrapper(q));
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public List<AssetVo> listAll(AssetQuery q) {
        return toVos(assetMapper.selectList(wrapper(q).last("LIMIT 5000")));
    }

    private QueryWrapper<EqpAsset> wrapper(AssetQuery q) {
        QueryWrapper<EqpAsset> w = new QueryWrapper<>();
        // 默认只看在账设备；要查报废的传 active=0
        w.eq("active", q.getActive() == null ? 1 : q.getActive());
        if (StringUtils.hasText(q.getSystem())) {
            w.eq("system", q.getSystem());
        }
        if (StringUtils.hasText(q.getStatus())) {
            w.eq("status", q.getStatus());
        }
        if (StringUtils.hasText(q.getCritical())) {
            w.eq("critical", q.getCritical());
        }
        if (q.getCategoryId() != null) {
            Set<Long> ids = Boolean.FALSE.equals(q.getIncludeChild())
                    ? Set.of(q.getCategoryId()) : categoryService.subtreeIds(q.getCategoryId());
            if (ids.isEmpty()) {
                w.eq("id", -1);
            } else {
                w.in("category_id", ids);
            }
        }
        if (q.getLocationId() != null) {
            Set<Long> ids = Boolean.FALSE.equals(q.getIncludeChild())
                    ? Set.of(q.getLocationId()) : locationService.subtreeIds(q.getLocationId(), true);
            if (ids.isEmpty()) {
                w.eq("id", -1);
            } else {
                w.in("location_id", ids);
            }
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like("eqp_no", kw).or().like("name", kw)
                    .or().like("brand", kw).or().like("model", kw)
                    .or().like("serial_no", kw).or().like("keeper", kw)
                    .or().like("install_place", kw));
        }
        // A 类设备置顶，同级按编号排，现场找设备更快
        w.orderByAsc("critical").orderByAsc("location_id").orderByAsc("eqp_no");
        return w;
    }

    private List<AssetVo> toVos(List<EqpAsset> assets) {
        if (assets.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, EqpCategory> cats = categoryMapper.selectList(null).stream()
                .collect(Collectors.toMap(EqpCategory::getId, c -> c, (a, b) -> a));
        Map<Long, String> locPath = new HashMap<>();
        Map<Long, String> locName = new HashMap<>();
        for (EqpLocation l : locationMapper.selectList(null)) {
            locName.put(l.getId(), l.getName());
            locPath.put(l.getId(), locationService.fullPath(l.getId()));
        }
        Map<Long, EqpAssetMapper.EqpMntStat> stats = new HashMap<>();
        for (EqpAssetMapper.EqpMntStat s : assetMapper.selectMntStatByEquipment(LocalDate.now())) {
            if (s.getEqpId() != null) {
                stats.put(s.getEqpId(), s);
            }
        }
        List<AssetVo> vos = new ArrayList<>(assets.size());
        for (EqpAsset a : assets) {
            AssetVo vo = toVo(a, cats, locName, locPath);
            EqpAssetMapper.EqpMntStat s = stats.get(a.getId());
            if (s != null) {
                vo.setMntCount(s.getMntCount());
                vo.setLastMntDate(fmt(s.getLastDate()));
                vo.setNextMntDate(fmt(s.getNextDate()));
            } else {
                vo.setMntCount(0);
            }
            vos.add(vo);
        }
        return vos;
    }

    private AssetVo toVo(EqpAsset a, Map<Long, EqpCategory> cats,
                         Map<Long, String> locName, Map<Long, String> locPath) {
        AssetVo vo = new AssetVo();
        vo.setId(a.getId());
        vo.setEqpNo(a.getEqpNo());
        vo.setAssetNo(a.getAssetNo());
        vo.setName(a.getName());
        vo.setCategoryId(a.getCategoryId());
        EqpCategory cat = a.getCategoryId() == null ? null : cats.get(a.getCategoryId());
        vo.setCategoryName(cat == null ? "" : cat.getName());
        vo.setSystem(a.getSystem());
        vo.setSystemLabel(EqpConstants.sysLabel(a.getSystem()));
        vo.setLocationId(a.getLocationId());
        vo.setLocationName(a.getLocationId() == null ? "" : locName.getOrDefault(a.getLocationId(), ""));
        vo.setLocationPath(a.getLocationId() == null ? "" : locPath.getOrDefault(a.getLocationId(), ""));
        vo.setInstallPlace(a.getInstallPlace());
        vo.setBrand(a.getBrand());
        vo.setModel(a.getModel());
        vo.setSerialNo(a.getSerialNo());
        vo.setPower(a.getPower());
        vo.setSpec(a.getSpec());
        vo.setKeeper(a.getKeeper());
        vo.setKeeperId(a.getKeeperId());
        vo.setVendor(a.getVendor());
        vo.setContractId(a.getContractId());
        vo.setInstallDate(a.getInstallDate());
        vo.setAcceptDate(a.getAcceptDate());
        vo.setWarrantyEnd(a.getWarrantyEnd());
        vo.setDesignLife(a.getDesignLife());
        vo.setScrapDate(a.getScrapDate());
        vo.setStatus(a.getStatus());
        vo.setStatusLabel(EqpConstants.statusLabel(a.getStatus()));
        vo.setCritical(a.getCritical());
        vo.setCriticalLabel(EqpConstants.criticalLabel(a.getCritical()));
        vo.setActive(a.getActive());
        vo.setQty(a.getQty());
        vo.setRemark(a.getRemark());
        vo.setQrPrintedAt(a.getQrPrintedAt());
        if (a.getWarrantyEnd() != null) {
            vo.setWarrantyDays(ChronoUnit.DAYS.between(LocalDate.now(), a.getWarrantyEnd()));
        }
        if (a.getInstallDate() != null) {
            double years = ChronoUnit.DAYS.between(a.getInstallDate(), LocalDate.now()) / 365.25;
            vo.setAgeYears(Math.round(years * 10) / 10.0);
        }
        return vo;
    }

    public AssetDetailVo detail(Long id) {
        EqpAsset a = getEntity(id);
        List<AssetVo> one = toVos(List.of(a));
        AssetDetailVo vo = new AssetDetailVo();
        if (!one.isEmpty()) {
            org.springframework.beans.BeanUtils.copyProperties(one.get(0), vo);
        }
        vo.setParams(paramVos(id));
        vo.setAttaches(attachVos(id));
        vo.setLogs(logVos(id));
        vo.setMntItems(mntRefs(a));
        return vo;
    }

    public EqpAsset getEntity(Long id) {
        EqpAsset a = assetMapper.selectById(id);
        if (a == null) {
            throw BizException.notFound("设备不存在或已删除");
        }
        return a;
    }

    private List<ParamVo> paramVos(Long assetId) {
        return paramMapper.selectList(new LambdaQueryWrapper<EqpParam>()
                        .eq(EqpParam::getAssetId, assetId).orderByAsc(EqpParam::getSort))
                .stream().map(p -> {
                    ParamVo v = new ParamVo();
                    v.setId(p.getId());
                    v.setCode(p.getCode());
                    v.setName(p.getName());
                    v.setValue(p.getParamValue());
                    v.setUnit(p.getUnit());
                    v.setSort(p.getSort());
                    return v;
                }).collect(Collectors.toList());
    }

    private List<AttachVo> attachVos(Long assetId) {
        return attachMapper.selectList(new LambdaQueryWrapper<EqpAttach>()
                        .eq(EqpAttach::getAssetId, assetId).orderByDesc(EqpAttach::getId))
                .stream().map(x -> {
                    AttachVo v = new AttachVo();
                    v.setId(x.getId());
                    v.setAssetId(x.getAssetId());
                    v.setKind(x.getKind());
                    v.setKindLabel(EqpConstants.attachKindLabel(x.getKind()));
                    v.setFileName(x.getFileName());
                    v.setFileSize(x.getFileSize());
                    v.setSizeLabel(sizeLabel(x.getFileSize()));
                    v.setContentType(x.getContentType());
                    v.setRemark(x.getRemark());
                    v.setCreatedAt(x.getCreatedAt() == null ? "" : x.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                    return v;
                }).collect(Collectors.toList());
    }

    private String sizeLabel(Long size) {
        if (size == null) {
            return "";
        }
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024 * 1024) {
            return String.format("%.0f KB", size / 1024.0);
        }
        return String.format("%.1f MB", size / 1024.0 / 1024.0);
    }

    private List<LogVo> logVos(Long assetId) {
        List<EqpLog> rows = logMapper.selectList(new LambdaQueryWrapper<EqpLog>()
                .eq(EqpLog::getAssetId, assetId).orderByDesc(EqpLog::getId).last("LIMIT 200"));
        List<LogVo> out = new ArrayList<>(rows.size());
        for (EqpLog r : rows) {
            LogVo v = new LogVo();
            v.setId(r.getId());
            v.setType(r.getType());
            v.setTypeLabel(EqpConstants.logTypeLabel(r.getType()));
            v.setBeforeJson(r.getBeforeJson());
            v.setAfterJson(r.getAfterJson());
            v.setReason(r.getReason());
            v.setOperator(r.getOperator());
            v.setCreatedAt(r.getCreatedAt() == null ? "" : r.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
            v.setSummary(summary(r));
            out.add(v);
        }
        return out;
    }

    /** 「状态：在用 → 维修中」这种一句话摘要，前后 JSON 里挑出真正变化的字段 */
    private String summary(EqpLog r) {
        Map<String, Object> before = parseMap(r.getBeforeJson());
        Map<String, Object> after = parseMap(r.getAfterJson());
        if (before.isEmpty() && after.isEmpty()) {
            return "";
        }
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(before.keySet());
        keys.addAll(after.keySet());
        List<String> parts = new ArrayList<>();
        for (String k : keys) {
            Object bv = before.get(k);
            Object av = after.get(k);
            if (Objects.equals(str(bv), str(av))) {
                continue;
            }
            parts.add(k + "：" + (StringUtils.hasText(str(bv)) ? str(bv) : "—")
                    + " → " + (StringUtils.hasText(str(av)) ? str(av) : "—"));
        }
        return String.join("；", parts);
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> m = JsonUtils.parseMap(json);
        return m.isEmpty() ? new LinkedHashMap<>() : new LinkedHashMap<>(m);
    }

    /** 设备下的维保项目 + 每个项目的最近实施 / 下次计划 */
    private List<MntRefVo> mntRefs(EqpAsset a) {
        List<MntItem> items = mntItemMapper.selectList(new LambdaQueryWrapper<MntItem>()
                .eq(MntItem::getEqpId, a.getId()).orderByAsc(MntItem::getId));
        if (items.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, EqpAssetMapper.ItemStat> stats = new HashMap<>();
        for (EqpAssetMapper.ItemStat s : assetMapper.selectWorkStatByItem(LocalDate.now())) {
            if (s.getItemId() != null) {
                stats.put(s.getItemId(), s);
            }
        }
        List<MntRefVo> out = new ArrayList<>(items.size());
        for (MntItem i : items) {
            MntRefVo v = new MntRefVo();
            v.setId(i.getId());
            v.setName(i.getName());
            v.setCycle(i.getCycle());
            v.setCycleLabel(EqpConstants.cycleLabel(i.getCycle()));
            v.setMode(i.getMode());
            v.setModeLabel(EqpConstants.modeLabel(i.getMode()));
            v.setActive(i.getActive());
            EqpAssetMapper.ItemStat s = stats.get(i.getId());
            if (s != null) {
                v.setLastDate(fmt(s.getLastDate()));
                v.setNextDate(fmt(s.getNextDate()));
                v.setDoneCount(s.getDoneCount());
                v.setOverdue(s.getOverdueCount() != null && s.getOverdueCount() > 0);
            } else {
                v.setDoneCount(0);
                v.setOverdue(false);
            }
            out.add(v);
        }
        return out;
    }

    private String fmt(LocalDate d) {
        return d == null ? "" : d.format(DAY);
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(AssetSaveRequest req) {
        EqpCategory cat = categoryService.getEntity(req.getCategoryId());
        if (req.getLocationId() == null) {
            throw BizException.param("请选择设备所在位置");
        }
        locationService.getEntity(req.getLocationId());

        EqpAsset a = new EqpAsset();
        apply(a, req, cat);
        if (StringUtils.hasText(req.getEqpNo())) {
            if (assetMapper.countByNo(req.getEqpNo().trim(), 0L) > 0) {
                throw BizException.conflict("设备编号「" + req.getEqpNo().trim() + "」已存在");
            }
            a.setEqpNo(req.getEqpNo().trim());
        }
        if (a.getStatus() == null) {
            a.setStatus(EqpConstants.STATUS_IN_USE);
        }
        if (EqpConstants.STATUS_SCRAPPED.equals(a.getStatus())) {
            throw BizException.param("新建设备不能直接是报废状态");
        }
        a.setActive(1);

        // 自动编号：编号唯一索引兜底，撞号就重算，最多试三次
        for (int i = 0; ; i++) {
            if (!StringUtils.hasText(a.getEqpNo())) {
                a.setEqpNo(genNo(cat, req.getLocationId()));
            }
            try {
                assetMapper.insert(a);
                break;
            } catch (DuplicateKeyException e) {
                if (i >= 2) {
                    throw BizException.conflict("自动生成设备编号失败，请手工填写编号");
                }
                a.setEqpNo(null);
                a.setId(null);
            }
        }
        saveParams(a.getId(), req.getParams());
        Map<String, String> after = new LinkedHashMap<>();
        after.put("编号", a.getEqpNo());
        after.put("名称", a.getName());
        after.put("分类", cat.getName());
        after.put("位置", locationService.fullPath(a.getLocationId()));
        after.put("状态", EqpConstants.statusLabel(a.getStatus()));
        writeLog(a.getId(), "CREATE", null, after, StringUtils.hasText(req.getReason()) ? req.getReason() : "建档");
        return a.getId();
    }

    @Transactional
    public void update(Long id, AssetSaveRequest req) {
        EqpAsset a = getEntity(id);
        EqpCategory cat = categoryService.getEntity(req.getCategoryId());
        locationService.getEntity(req.getLocationId());

        Map<String, String> before = snapshot(a);
        String oldStatus = a.getStatus();

        apply(a, req, cat);
        if (StringUtils.hasText(req.getEqpNo()) && !req.getEqpNo().trim().equals(a.getEqpNo())) {
            if (assetMapper.countByNo(req.getEqpNo().trim(), id) > 0) {
                throw BizException.conflict("设备编号「" + req.getEqpNo().trim() + "」已存在");
            }
            a.setEqpNo(req.getEqpNo().trim());
        }
        if (EqpConstants.STATUS_SCRAPPED.equals(oldStatus)
                && !EqpConstants.STATUS_SCRAPPED.equals(a.getStatus())) {
            throw BizException.param("已报废的设备不能改回其他状态");
        }
        if (EqpConstants.STATUS_SCRAPPED.equals(a.getStatus()) && !EqpConstants.STATUS_SCRAPPED.equals(oldStatus)) {
            a.setActive(0);
            if (a.getScrapDate() == null) {
                a.setScrapDate(LocalDate.now());
            }
            pauseMntItems(id);
        }
        assetMapper.updateById(a);
        saveParams(id, req.getParams());

        Map<String, String> after = snapshot(a);
        if (!before.equals(after)) {
            writeLog(id, "UPDATE", diff(before, after), diff(after, before),
                    StringUtils.hasText(req.getReason()) ? req.getReason() : "编辑设备信息");
        }
    }

    /** 只在「误建」时允许删除；已有维保项目或已报废的一律走报废流程 */
    @Transactional
    public void delete(Long id) {
        EqpAsset a = getEntity(id);
        long refs = mntItemMapper.selectCount(new LambdaQueryWrapper<MntItem>().eq(MntItem::getEqpId, id));
        if (refs > 0) {
            throw BizException.param("该设备已关联 " + refs + " 个维保项目，不能删除；设备不再使用请改为「报废」");
        }
        if (EqpConstants.STATUS_SCRAPPED.equals(a.getStatus())) {
            throw BizException.param("已报废的设备保留台账，不能删除");
        }
        paramMapper.delete(new LambdaQueryWrapper<EqpParam>().eq(EqpParam::getAssetId, id));
        attachMapper.delete(new LambdaQueryWrapper<EqpAttach>().eq(EqpAttach::getAssetId, id));
        assetMapper.deleteById(id);
        Map<String, String> before = new LinkedHashMap<>();
        before.put("编号", a.getEqpNo());
        before.put("名称", a.getName());
        writeLog(id, "UPDATE", before, null, "删除误建设备");
    }

    @Transactional
    public Map<String, Object> changeStatus(Long id, StatusChangeRequest req) {
        EqpAsset a = getEntity(id);
        String target = req.getStatus();
        if (!EqpConstants.isStatus(target)) {
            throw BizException.param("状态只能是 STOCK / IN_USE / REPAIR / IDLE / STOPPED / SCRAPPED");
        }
        if (target.equals(a.getStatus())) {
            throw BizException.param("设备已经是「" + EqpConstants.statusLabel(target) + "」状态");
        }
        if (EqpConstants.STATUS_SCRAPPED.equals(a.getStatus())) {
            throw BizException.param("已报废的设备状态不可回退，如确需恢复请重新建档");
        }

        Map<String, String> before = new LinkedHashMap<>();
        before.put("状态", EqpConstants.statusLabel(a.getStatus()));
        a.setStatus(target);
        int paused = 0;
        if (EqpConstants.STATUS_SCRAPPED.equals(target)) {
            a.setActive(0);
            a.setScrapDate(req.getScrapDate() == null ? LocalDate.now() : req.getScrapDate());
            paused = pauseMntItems(id);
        }
        assetMapper.updateById(a);

        Map<String, String> after = new LinkedHashMap<>();
        after.put("状态", EqpConstants.statusLabel(target));
        if (EqpConstants.STATUS_SCRAPPED.equals(target)) {
            after.put("报废日期", a.getScrapDate().format(DAY));
        }
        writeLog(id, EqpConstants.STATUS_SCRAPPED.equals(target) ? "SCRAP" : "STATUS", before, after, req.getReason());

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("status", target);
        ret.put("statusLabel", EqpConstants.statusLabel(target));
        ret.put("pausedMnt", paused);
        return ret;
    }

    @Transactional
    public void move(Long id, MoveRequest req) {
        EqpAsset a = getEntity(id);
        if (Objects.equals(a.getLocationId(), req.getLocationId())) {
            throw BizException.param("设备已经在该位置，无需调拨");
        }
        locationService.getEntity(req.getLocationId());
        Map<String, String> before = new LinkedHashMap<>();
        before.put("位置", locationService.fullPath(a.getLocationId()));
        a.setLocationId(req.getLocationId());
        if (req.getInstallPlace() != null) {
            a.setInstallPlace(req.getInstallPlace());
        }
        assetMapper.updateById(a);
        Map<String, String> after = new LinkedHashMap<>();
        after.put("位置", locationService.fullPath(req.getLocationId()));
        if (StringUtils.hasText(req.getInstallPlace())) {
            after.put("位置补充", req.getInstallPlace());
        }
        writeLog(id, "MOVE", before, after,
                StringUtils.hasText(req.getReason()) ? req.getReason() : "位置调拨");
    }

    /** 报废设备时把关联维保项目一起停用，返回停用条数 */
    private int pauseMntItems(Long assetId) {
        List<MntItem> items = mntItemMapper.selectList(new LambdaQueryWrapper<MntItem>()
                .eq(MntItem::getEqpId, assetId).eq(MntItem::getActive, 1));
        int n = 0;
        for (MntItem i : items) {
            i.setActive(0);
            mntItemMapper.updateById(i);
            n++;
        }
        return n;
    }

    private void apply(EqpAsset a, AssetSaveRequest req, EqpCategory cat) {
        a.setName(req.getName().trim());
        a.setCategoryId(cat.getId());
        a.setSystem(StringUtils.hasText(req.getSystem()) ? req.getSystem() : cat.getSystem());
        a.setLocationId(req.getLocationId());
        a.setInstallPlace(req.getInstallPlace());
        a.setBrand(req.getBrand());
        a.setModel(req.getModel());
        a.setSerialNo(req.getSerialNo());
        a.setPower(req.getPower());
        a.setSpec(req.getSpec());
        a.setKeeper(req.getKeeper());
        a.setKeeperId(req.getKeeperId());
        a.setVendor(req.getVendor());
        a.setContractId(req.getContractId());
        a.setAssetNo(req.getAssetNo());
        a.setInstallDate(req.getInstallDate());
        a.setAcceptDate(req.getAcceptDate());
        a.setWarrantyEnd(req.getWarrantyEnd());
        a.setDesignLife(req.getDesignLife());
        a.setCritical(StringUtils.hasText(req.getCritical()) && EqpConstants.isCritical(req.getCritical())
                ? req.getCritical() : "B");
        if (StringUtils.hasText(req.getStatus()) && EqpConstants.isStatus(req.getStatus())) {
            a.setStatus(req.getStatus());
        } else if (a.getStatus() == null) {
            a.setStatus(EqpConstants.STATUS_IN_USE);
        }
        a.setQty(1);
        a.setRemark(req.getRemark());
    }

    private Map<String, String> snapshot(EqpAsset a) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("编号", a.getEqpNo());
        m.put("名称", a.getName());
        EqpCategory cat = a.getCategoryId() == null ? null : categoryMapper.selectById(a.getCategoryId());
        m.put("分类", cat == null ? "" : cat.getName());
        m.put("系统", EqpConstants.sysLabel(a.getSystem()));
        m.put("位置", locationService.fullPath(a.getLocationId()));
        m.put("品牌", a.getBrand());
        m.put("规格型号", a.getModel());
        m.put("出厂编号", a.getSerialNo());
        m.put("责任人", a.getKeeper());
        m.put("供应商", a.getVendor());
        m.put("状态", EqpConstants.statusLabel(a.getStatus()));
        m.put("关键等级", a.getCritical());
        m.put("安装日期", fmt(a.getInstallDate()));
        m.put("质保到期", fmt(a.getWarrantyEnd()));
        m.put("备注", a.getRemark());
        return m;
    }

    /** 取 b 相对 a 有变化的字段值 */
    private Map<String, String> diff(Map<String, String> a, Map<String, String> b) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : b.entrySet()) {
            if (!Objects.equals(a.get(e.getKey()), e.getValue())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    private void saveParams(Long assetId, List<ParamRow> rows) {
        if (rows == null) {
            return;
        }
        paramMapper.delete(new LambdaQueryWrapper<EqpParam>().eq(EqpParam::getAssetId, assetId));
        int sort = 1;
        for (ParamRow r : rows) {
            if (!StringUtils.hasText(r.getName()) && !StringUtils.hasText(r.getCode())) {
                continue;
            }
            EqpParam p = new EqpParam();
            p.setAssetId(assetId);
            p.setCode(StringUtils.hasText(r.getCode()) ? r.getCode() : "P" + sort);
            p.setName(StringUtils.hasText(r.getName()) ? r.getName() : r.getCode());
            p.setParamValue(r.getValue());
            p.setUnit(r.getUnit());
            p.setSort(r.getSort() == null ? sort : r.getSort());
            paramMapper.insert(p);
            sort++;
        }
    }

    @Transactional
    public void markQrPrinted(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            EqpAsset a = assetMapper.selectById(id);
            if (a != null) {
                a.setQrPrintedAt(LocalDateTime.now());
                assetMapper.updateById(a);
            }
        }
    }

    // ---------------------------------------------------------------- 编号

    /** 编号 = 分类/系统缩写 - 位置末段 - 3 位流水，如 HVAC-B1-012 */
    private String genNo(EqpCategory cat, Long locationId) {
        String abbr = categoryService.abbrOf(cat);
        String loc = locShort(locationId);
        // 分类缩写与位置简码撞了就不重复写（如冷冻机房的冷水机组：CHILL-001 而不是 CHILL-CHILL-001）
        String prefix = abbr.equalsIgnoreCase(loc) ? abbr + "-" : abbr + "-" + loc + "-";
        int max = 0;
        for (String no : assetMapper.selectNosWithPrefix(prefix)) {
            if (no == null || no.length() <= prefix.length()) {
                continue;
            }
            try {
                max = Math.max(max, Integer.parseInt(no.substring(prefix.length()).trim()));
            } catch (NumberFormatException ignored) {
                // 手工编号不是纯数字，跳过
            }
        }
        return prefix + String.format("%03d", max + 1);
    }

    private String locShort(Long locationId) {
        if (locationId == null) {
            return "NA";
        }
        EqpLocation l = locationMapper.selectById(locationId);
        if (l == null) {
            return "NA";
        }
        String code = l.getCode() == null ? "" : l.getCode().trim().toUpperCase();
        String seg = code.contains("-") ? code.substring(code.lastIndexOf('-') + 1) : code;
        if (seg.isEmpty()) {
            seg = "L" + l.getId();
        }
        return seg.length() > 6 ? seg.substring(0, 6) : seg;
    }

    // ---------------------------------------------------------------- 统计

    public AssetStatsVo stats() {
        List<EqpAsset> all = assetMapper.selectList(null);
        AssetStatsVo vo = new AssetStatsVo();
        Map<String, Long> bySystem = new LinkedHashMap<>();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byLocation = new LinkedHashMap<>();
        Map<String, Long> byCategory = new LinkedHashMap<>();
        Map<Long, String> locName = new HashMap<>();
        for (EqpLocation l : locationMapper.selectList(null)) {
            locName.put(l.getId(), l.getName());
        }
        Map<Long, String> catName = new HashMap<>();
        for (EqpCategory c : categoryMapper.selectList(null)) {
            catName.put(c.getId(), c.getName());
        }
        Map<Long, EqpAssetMapper.EqpMntStat> mntStat = new HashMap<>();
        for (EqpAssetMapper.EqpMntStat s : assetMapper.selectMntStatByEquipment(LocalDate.now())) {
            if (s.getEqpId() != null) {
                mntStat.put(s.getEqpId(), s);
            }
        }
        LocalDate today = LocalDate.now();
        for (EqpAsset a : all) {
            String st = a.getStatus() == null ? "" : a.getStatus();
            switch (st) {
                case EqpConstants.STATUS_IN_USE -> vo.setInUse(vo.getInUse() + 1);
                case EqpConstants.STATUS_REPAIR -> vo.setRepair(vo.getRepair() + 1);
                case EqpConstants.STATUS_IDLE -> vo.setIdle(vo.getIdle() + 1);
                case EqpConstants.STATUS_STOPPED -> vo.setStopped(vo.getStopped() + 1);
                case EqpConstants.STATUS_STOCK -> vo.setStock(vo.getStock() + 1);
                case EqpConstants.STATUS_SCRAPPED -> vo.setScrapped(vo.getScrapped() + 1);
                default -> { }
            }
            vo.setTotal(vo.getTotal() + 1);
            if ("A".equals(a.getCritical())) {
                vo.setCriticalA(vo.getCriticalA() + 1);
            }
            if (a.getWarrantyEnd() != null) {
                long days = ChronoUnit.DAYS.between(today, a.getWarrantyEnd());
                if (days >= 0 && days <= 90) {
                    vo.setWarrantySoon(vo.getWarrantySoon() + 1);
                }
            }
            EqpAssetMapper.EqpMntStat s = mntStat.get(a.getId());
            if (s != null && s.getOverdueCount() != null && s.getOverdueCount() > 0) {
                vo.setOverdueMaint(vo.getOverdueMaint() + 1);
            }
            bySystem.merge(EqpConstants.sysLabel(a.getSystem()), 1L, Long::sum);
            byStatus.merge(EqpConstants.statusLabel(st), 1L, Long::sum);
            byLocation.merge(locName.getOrDefault(a.getLocationId(), "未指定"), 1L, Long::sum);
            byCategory.merge(catName.getOrDefault(a.getCategoryId(), "未分类"), 1L, Long::sum);
        }
        long running = vo.getInUse() + vo.getRepair();
        vo.setIntactRate(running == 0 ? "-" : String.format("%.1f%%", vo.getInUse() * 100.0 / running));
        vo.setBySystem(groupRows(bySystem));
        vo.setByStatus(groupRows(byStatus));
        vo.setByLocation(groupRows(byLocation));
        vo.setByCategory(groupRows(byCategory));
        return vo;
    }

    private List<AssetStatsVo.GroupRow> groupRows(Map<String, Long> map) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .map(e -> new AssetStatsVo.GroupRow(e.getKey(), e.getKey(), e.getValue()))
                .collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- 导出 / 下拉

    public void export(AssetQuery q, HttpServletResponse response) {
        List<AssetVo> list = listAll(q);
        List<AssetExportRow> rows = new ArrayList<>(list.size());
        int i = 1;
        for (AssetVo v : list) {
            AssetExportRow r = new AssetExportRow();
            r.setNo(i++);
            r.setEqpNo(v.getEqpNo());
            r.setName(v.getName());
            r.setCategoryName(v.getCategoryName());
            r.setSystemLabel(v.getSystemLabel());
            r.setLocationPath(v.getLocationPath());
            r.setInstallPlace(v.getInstallPlace());
            r.setBrand(v.getBrand());
            r.setModel(v.getModel());
            r.setSerialNo(v.getSerialNo());
            r.setPower(v.getPower());
            r.setKeeper(v.getKeeper());
            r.setVendor(v.getVendor());
            r.setInstallDate(v.getInstallDate() == null ? "" : v.getInstallDate().format(DAY));
            r.setWarrantyEnd(v.getWarrantyEnd() == null ? "" : v.getWarrantyEnd().format(DAY));
            r.setStatusLabel(v.getStatusLabel());
            r.setCritical(v.getCritical());
            r.setMntCount(v.getMntCount());
            r.setLastMntDate(v.getLastMntDate());
            r.setNextMntDate(v.getNextMntDate());
            r.setRemark(v.getRemark());
            rows.add(r);
        }
        String file = (q.getActive() != null && q.getActive() == 0 ? "设备台账-已报废" : "设备台账")
                + "-" + LocalDate.now().format(DAY);
        ExcelHelper.write(response, file, "设备台账", AssetExportRow.class, rows);
    }

    /** 维保项目里选设备用：只给在账设备的精简信息 */
    public List<Map<String, Object>> options(String keyword) {
        QueryWrapper<EqpAsset> w = new QueryWrapper<EqpAsset>().eq("active", 1);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like("eqp_no", kw).or().like("name", kw));
        }
        w.orderByAsc("eqp_no").last("LIMIT 100");
        Map<Long, String> locPath = new HashMap<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (EqpAsset a : assetMapper.selectList(w)) {
            String path = locPath.computeIfAbsent(a.getLocationId(), locationService::fullPath);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("eqpNo", a.getEqpNo());
            m.put("name", a.getName());
            m.put("system", a.getSystem());
            m.put("location", path);
            m.put("label", a.getEqpNo() + " · " + a.getName() + (path.isEmpty() ? "" : "（" + path + "）"));
            out.add(m);
        }
        return out;
    }

    /** 给维保模块用：某设备是否在账、状态是否参与排程 */
    public boolean schedulable(Long assetId) {
        EqpAsset a = assetMapper.selectById(assetId);
        return a != null && a.getActive() != null && a.getActive() == 1
                && !EqpConstants.pausesMaintenance(a.getStatus());
    }

    private void writeLog(Long assetId, String type, Map<String, String> before,
                          Map<String, String> after, String reason) {
        try {
            EqpLog row = new EqpLog();
            row.setAssetId(assetId);
            row.setType(type);
            row.setBeforeJson(before == null || before.isEmpty() ? null : JsonUtils.toJson(before));
            row.setAfterJson(after == null || after.isEmpty() ? null : JsonUtils.toJson(after));
            row.setReason(reason);
            LoginUser u = UserContext.get();
            row.setOperator(u == null ? "系统" : (StringUtils.hasText(u.getRealName()) ? u.getRealName() : u.getUsername()));
            logMapper.insert(row);
        } catch (Exception e) {
            // 履历写失败不影响主流程，但要留痕
            log.warn("写设备履历失败 assetId={} type={}: {}", assetId, type, e.getMessage());
        }
    }
}
