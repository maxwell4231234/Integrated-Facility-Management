package com.company.pm.maintenance.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.query.CellStat;
import com.company.pm.maintenance.dto.query.ItemQuery;
import com.company.pm.maintenance.dto.request.ItemSaveRequest;
import com.company.pm.maintenance.dto.vo.ItemVo;
import com.company.pm.maintenance.dto.vo.SchedulePreviewVo;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.entity.MntWork;
import com.company.pm.maintenance.excel.ItemExportRow;
import com.company.pm.maintenance.mapper.MntItemMapper;
import com.company.pm.maintenance.mapper.MntWorkMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 项目库：维保项目的主数据。保存时可顺带重算该年度排程。
 */
@Service
public class MntItemService {

    private static final Logger log = LoggerFactory.getLogger(MntItemService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final MntItemMapper itemMapper;
    private final MntWorkMapper workMapper;
    private final MntScheduleService scheduleService;
    private final com.company.pm.common.archive.ArchiveService archiveService;

    public MntItemService(MntItemMapper itemMapper, MntWorkMapper workMapper,
                          MntScheduleService scheduleService,
                          com.company.pm.common.archive.ArchiveService archiveService) {
        this.itemMapper = itemMapper;
        this.workMapper = workMapper;
        this.scheduleService = scheduleService;
        this.archiveService = archiveService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<ItemVo> page(ItemQuery q) {
        int year = q.getYear() == null ? LocalDate.now().getYear() : q.getYear();
        Page<MntItem> p = itemMapper.selectPage(q.toPage(), wrapper(q));
        List<ItemVo> vos = toVos(p.getRecords(), year);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 导出用游标批次大小：按 id 分批查，不再受单条 LIMIT 5000 截断 */
    private static final int EXPORT_BATCH = 500;

    public List<MntItem> listAll(ItemQuery q) {
        return itemMapper.selectList(wrapper(q));
    }

    /** 导出专用：按 id 游标每批 500 循环取到空批，条数无上界 */
    public List<MntItem> listAllByCursor(ItemQuery q) {
        List<MntItem> all = new ArrayList<>();
        long lastId = 0L;
        while (true) {
            List<MntItem> batch = itemMapper.selectList(filter(q)
                    .gt(MntItem::getId, lastId)
                    .orderByAsc(MntItem::getId)
                    .last("LIMIT " + EXPORT_BATCH));
            if (batch == null || batch.isEmpty()) {
                break;
            }
            all.addAll(batch);
            lastId = batch.get(batch.size() - 1).getId();
            if (batch.size() < EXPORT_BATCH) {
                break;
            }
        }
        return all;
    }

    /** 查询条件（不含排序，分页/游标各自决定顺序） */
    private LambdaQueryWrapper<MntItem> filter(ItemQuery q) {
        LambdaQueryWrapper<MntItem> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getSystem()), MntItem::getSystem, q.getSystem())
                .eq(StringUtils.hasText(q.getMode()), MntItem::getMode, q.getMode())
                .eq(StringUtils.hasText(q.getCycle()), MntItem::getCycle, q.getCycle())
                .eq(q.getActive() != null, MntItem::getActive, q.getActive());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(MntItem::getName, kw)
                    .or().like(MntItem::getContent, kw)
                    .or().like(MntItem::getOwner, kw)
                    .or().like(MntItem::getVendor, kw));
        }
        return w;
    }

    private LambdaQueryWrapper<MntItem> wrapper(ItemQuery q) {
        return filter(q).orderByAsc(MntItem::getSystem).orderByAsc(MntItem::getId);
    }

    public List<Map<String, Object>> options() {
        return itemMapper.selectList(new LambdaQueryWrapper<MntItem>()
                        .eq(MntItem::getActive, 1)
                        .orderByAsc(MntItem::getSystem).orderByAsc(MntItem::getName))
                .stream()
                .map(i -> Map.<String, Object>of(
                        "id", i.getId(),
                        "name", i.getName() == null ? "" : i.getName(),
                        "system", i.getSystem() == null ? "" : i.getSystem(),
                        "label", "[" + MntConstants.sysLabel(i.getSystem()) + "] " + i.getName()))
                .collect(Collectors.toList());
    }

    public MntItem getEntity(Long id) {
        MntItem item = itemMapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("维保项目不存在或已删除");
        }
        return item;
    }

    public ItemVo get(Long id, Integer year) {
        MntItem item = getEntity(id);
        return toVos(List.of(item), year == null ? LocalDate.now().getYear() : year).get(0);
    }

    public void checkNameUnique(String name, Long excludeId) {
        Long cnt = itemMapper.selectCount(new LambdaQueryWrapper<MntItem>()
                .eq(MntItem::getName, name)
                .ne(excludeId != null, MntItem::getId, excludeId));
        if (cnt != null && cnt > 0) {
            throw BizException.conflict("维保名称已存在：" + name);
        }
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(ItemSaveRequest req) {
        validate(req);
        String name = req.getName().trim();
        checkNameUnique(name, null);
        MntItem item = new MntItem();
        apply(item, req);
        item.setName(name);
        item.setActive(req.getActive() == null ? 1 : req.getActive());
        item.setStartMonth(MntScheduleService.clampStartMonth(req.getStartMonth()));
        item.setAnchorDay(MntScheduleService.clampAnchor(req.getAnchorDay()));
        itemMapper.insert(item);
        AuditContext.setTargetId(item.getId());

        int year = req.getYear() == null ? LocalDate.now().getYear() : req.getYear();
        if (!Boolean.FALSE.equals(req.getReschedule()) && item.getActive() == 1) {
            scheduleService.writeDates(item.getId(), year, item.getCycle(), item.getStartMonth(), item.getAnchorDay());
        }
        return item.getId();
    }

    @Transactional
    public void update(Long id, ItemSaveRequest req) {
        MntItem item = getEntity(id);
        validate(req);
        String name = req.getName().trim();
        checkNameUnique(name, id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(item), LocalDate.now().getYear()).get(0), 4000));
        AuditContext.setTargetId(id);

        String oldCycle = item.getCycle();
        Integer oldStart = item.getStartMonth();
        Integer oldAnchor = item.getAnchorDay();

        apply(item, req);
        item.setName(name);
        if (req.getActive() != null) {
            item.setActive(req.getActive());
        }
        item.setStartMonth(MntScheduleService.clampStartMonth(req.getStartMonth()));
        item.setAnchorDay(MntScheduleService.clampAnchor(req.getAnchorDay()));
        itemMapper.updateById(item);

        int year = req.getYear() == null ? LocalDate.now().getYear() : req.getYear();
        boolean scheduleChanged = !Objects.equals(oldCycle, item.getCycle())
                || !Objects.equals(oldStart, item.getStartMonth())
                || !Objects.equals(oldAnchor, item.getAnchorDay());
        if (!Boolean.FALSE.equals(req.getReschedule()) && (scheduleChanged || Boolean.TRUE.equals(req.getReschedule()))) {
            if (item.getActive() != null && item.getActive() == 1) {
                scheduleService.writeDates(id, year, item.getCycle(), item.getStartMonth(), item.getAnchorDay());
            }
        }
    }

    @Transactional
    public void delete(Long id) {
        MntItem item = getEntity(id);
        Long done = workMapper.selectCount(new LambdaQueryWrapper<MntWork>()
                .eq(MntWork::getItemId, id).eq(MntWork::getStatus, MntConstants.STATUS_DONE));
        if (done != null && done > 0) {
            throw BizException.conflict("该项目已有 " + done + " 条完成记录，不能删除；如需停排请改为「停用」");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(item), LocalDate.now().getYear()).get(0), 4000));
        AuditContext.setTargetId(id);

        // 无完成记录，排程一并清掉，避免留下孤儿作业；附件行由统一封装先删（不留孤儿附件）
        List<MntWork> works = workMapper.selectList(new LambdaQueryWrapper<MntWork>().eq(MntWork::getItemId, id));
        if (!works.isEmpty()) {
            List<Long> ids = works.stream().map(MntWork::getId).collect(Collectors.toList());
            scheduleService.deleteWorksPhysically(ids);
        }
        itemMapper.deleteById(id);
    }

    /**
     * 启用 / 停用项目。停用时顺手清掉该年「尚未开始登记」的空白未完成作业
     * （DONE 与已登记痕迹的 PENDING 保留）；启用不自动排程，由页面引导点一键排程。
     *
     * @return active + clearedWorks（本次清掉的空白作业数）+ keptWorks（保留的已登记/已完成作业数）
     */
    @Transactional
    public Map<String, Object> toggle(Long id) {
        MntItem item = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(item), LocalDate.now().getYear()).get(0), 4000));
        AuditContext.setTargetId(id);
        item.setActive(item.getActive() != null && item.getActive() == 1 ? 0 : 1);
        itemMapper.updateById(item);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("active", item.getActive());
        if (item.getActive() == 0) {
            MntScheduleService.SlotWriteResult cleared =
                    scheduleService.clearPending(id, LocalDate.now().getYear());
            out.put("clearedWorks", cleared.getDropped());
            out.put("keptWorks", cleared.getKept());
        }
        return out;
    }

    public SchedulePreviewVo preview(Integer year, String cycle, Integer startMonth, Integer anchorDay) {
        int y = year == null ? LocalDate.now().getYear() : year;
        return scheduleService.preview(y, cycle, startMonth, anchorDay);
    }

    /**
     * 合同模块关联后反写：项目库的合同号与合同区间。
     * 用 UpdateWrapper 显式 set，保证区间为空时也能把旧值清掉（updateById 会忽略 null）。
     * 只动这三个字段，不触发排程重算（合同区间变化不影响作业日期）。
     */
    /**
     * 合同模块专用：校验并锁定维保项目行（按 id 升序 FOR UPDATE），返回真实存在的 id。
     * 用于「同一项目同一时间只允许一份有效合同」的并发串行化。
     */
    public List<Long> lockExistingItems(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<Long> sorted = ids.stream().filter(java.util.Objects::nonNull)
                .distinct().sorted().collect(java.util.stream.Collectors.toList());
        java.util.List<Long> existing = new java.util.ArrayList<>();
        for (Long id : sorted) {
            if (itemMapper.lockOne(id) != null) {
                existing.add(id);
            }
        }
        return existing;
    }

    @Transactional
    public void syncContract(Long itemId, String contractNo, LocalDate start, LocalDate end) {
        if (itemId == null) {
            return;
        }
        MntItem item = itemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        itemMapper.update(null, new LambdaUpdateWrapper<MntItem>()
                .eq(MntItem::getId, itemId)
                .set(MntItem::getContractNo, contractNo)
                .set(MntItem::getContractStart, start)
                .set(MntItem::getContractEnd, end));
    }

    /**
     * 解除合同关联时清空反写。expectContractNo 不为空时，只有项目当前挂的正是该合同才清，
     * 避免误清后来接替的合同。
     */
    @Transactional
    public void clearContract(Long itemId, String expectContractNo) {
        if (itemId == null) {
            return;
        }
        MntItem item = itemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        if (StringUtils.hasText(expectContractNo) && !expectContractNo.equals(item.getContractNo())) {
            return;
        }
        itemMapper.update(null, new LambdaUpdateWrapper<MntItem>()
                .eq(MntItem::getId, itemId)
                .set(MntItem::getContractNo, null)
                .set(MntItem::getContractStart, null)
                .set(MntItem::getContractEnd, null));
    }

    // ---------------------------------------------------------------- 导出 / 模板

    public void export(ItemQuery q, HttpServletResponse response) {
        int year = q.getYear() == null ? LocalDate.now().getYear() : q.getYear();
        List<MntItem> items = listAllByCursor(q);
        List<ItemExportRow> rows = buildExportRows(items, year);
        ExcelHelper.write(response, year + "年度维保计划", "年度维保计划", ItemExportRow.class, rows);
        archive(year, rows);
    }

    public void template(HttpServletResponse response) {
        ItemExportRow r = new ItemExportRow();
        r.setNo(1);
        r.setName("1#冷水机组");
        r.setSystem("暖通空调");
        r.setMode("委外维保");
        r.setCycle("季度");
        r.setContent("检查冷媒压力、清洗换热器、记录运行参数（示例行，导入前请删除）");
        r.setOwner("机电班");
        r.setMonth1("季○");
        r.setMonth4("季○");
        r.setMonth7("季○");
        r.setMonth10("季○");
        r.setPlanCount(4);
        r.setDoneCount(0);
        r.setRate("0%");
        r.setYearStatus("进行中");
        r.setStartMonth(1);
        r.setAnchorDay(12);
        r.setVendor("/");
        r.setContractNo("/");
        r.setContractEnd("/");
        ExcelHelper.write(response, "年度维保计划导入模板", "年度维保计划", ItemExportRow.class, List.of(r));
    }

    private List<ItemExportRow> buildExportRows(List<MntItem> items, int year) {
        Map<Long, Map<Integer, String>> cellCodes = new HashMap<>();
        for (CellStat c : workMapper.selectCellStats(year, LocalDate.now())) {
            cellCodes.computeIfAbsent(c.getItemId(), k -> new HashMap<>()).put(c.getMonth(), c.getCycleCode());
        }
        Map<Long, CellStat> yearStats = new HashMap<>();
        for (CellStat c : workMapper.selectItemYearStats(year)) {
            yearStats.put(c.getItemId(), c);
        }
        List<ItemExportRow> rows = new ArrayList<>();
        int no = 0;
        for (MntItem it : items) {
            ItemExportRow r = new ItemExportRow();
            r.setNo(++no);
            r.setName(it.getName());
            r.setSystem(MntConstants.sysLabel(it.getSystem()));
            r.setMode(MntConstants.modeLabel(it.getMode()));
            r.setCycle(MntConstants.cycleLabel(it.getCycle()));
            r.setContent(it.getContent());
            r.setOwner(it.getOwner());
            r.setStartMonth(it.getStartMonth());
            r.setAnchorDay(it.getAnchorDay());
            r.setVendor(StringUtils.hasText(it.getVendor()) ? it.getVendor() : "/");
            r.setContractNo(StringUtils.hasText(it.getContractNo()) ? it.getContractNo() : "/");
            r.setContractEnd(it.getContractEnd() == null ? "/" : it.getContractEnd().format(DAY));
            r.setRemark(StringUtils.hasText(it.getRemark()) ? it.getRemark() : "/");

            Map<Integer, String> codes = cellCodes.getOrDefault(it.getId(), Map.of());
            for (int m = 1; m <= 12; m++) {
                r.setMonth(m, MntConstants.excelCell(codes.get(m)));
            }
            CellStat st = yearStats.get(it.getId());
            int total = st == null || st.getTotal() == null ? 0 : st.getTotal();
            int done = st == null || st.getDoneN() == null ? 0 : st.getDoneN();
            r.setPlanCount(total);
            r.setDoneCount(done);
            r.setRate(total == 0 ? "-" : Math.round(done * 100.0 / total) + "%");
            r.setYearStatus(total == 0 ? "未排程" : (done >= total ? "已完成" : (done > 0 ? "进行中" : "未开始")));
            rows.add(r);
        }
        return rows;
    }

    private void archive(int year, List<ItemExportRow> rows) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            EasyExcel.write(bos, ItemExportRow.class).sheet("年度维保计划").doWrite(rows);
            archiveService.archive(new ArchiveCommand()
                    .setModuleCode(ModuleCode.MAINTENANCE.getCode())
                    .setObjectType("mnt_item")
                    .setObjectId((long) year)
                    .setVersionNo(1)
                    .setFileName(year + "年度维保计划")
                    .setExt("xlsx")
                    .setContent(bos.toByteArray())
                    .setTriggerType("export"));
        } catch (Exception e) {
            log.warn("维保项目库导出归档失败 year={}：{}", year, e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 内部

    private void validate(ItemSaveRequest req) {
        if (!MntConstants.SYSTEMS.containsKey(req.getSystem())) {
            throw BizException.param("所属系统不合法");
        }
        if (!MntConstants.MODES.containsKey(req.getMode())) {
            throw BizException.param("执行方式不合法");
        }
        if (!MntConstants.isCycle(req.getCycle())) {
            throw BizException.param("维保周期不合法");
        }
        if (req.getContractStart() != null && req.getContractEnd() != null
                && req.getContractEnd().isBefore(req.getContractStart())) {
            throw BizException.param("合同到期日不能早于合同开始日");
        }
    }

    private void apply(MntItem item, ItemSaveRequest req) {
        item.setSystem(req.getSystem());
        item.setMode(req.getMode());
        item.setCycle(req.getCycle());
        item.setContent(req.getContent());
        item.setOwner(req.getOwner());
        item.setVendor(req.getVendor());
        item.setContractNo(req.getContractNo());
        item.setContractStart(req.getContractStart());
        item.setContractEnd(req.getContractEnd());
        item.setRemark(req.getRemark());
    }

    public List<ItemVo> toVos(List<MntItem> items, int year) {
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, CellStat> stats = new HashMap<>();
        for (CellStat c : workMapper.selectItemYearStats(year)) {
            stats.put(c.getItemId(), c);
        }
        List<ItemVo> vos = new ArrayList<>();
        for (MntItem it : items) {
            ItemVo vo = new ItemVo();
            vo.setId(it.getId());
            vo.setName(it.getName());
            vo.setSystem(it.getSystem());
            vo.setSystemLabel(MntConstants.sysLabel(it.getSystem()));
            vo.setMode(it.getMode());
            vo.setModeLabel(MntConstants.modeLabel(it.getMode()));
            vo.setCycle(it.getCycle());
            vo.setCycleLabel(MntConstants.cycleLabel(it.getCycle()));
            vo.setContent(it.getContent());
            vo.setOwner(it.getOwner());
            vo.setVendor(it.getVendor());
            vo.setContractNo(it.getContractNo());
            vo.setContractStart(it.getContractStart());
            vo.setContractEnd(it.getContractEnd());
            vo.setStartMonth(it.getStartMonth());
            vo.setAnchorDay(it.getAnchorDay());
            vo.setActive(it.getActive());
            vo.setRemark(it.getRemark());
            vo.setCreatedAt(it.getCreatedAt());

            CellStat st = stats.get(it.getId());
            int total = st == null || st.getTotal() == null ? 0 : st.getTotal();
            int done = st == null || st.getDoneN() == null ? 0 : st.getDoneN();
            vo.setPlanCount(total);
            vo.setDoneCount(done);
            vo.setRateLabel(total == 0 ? "-" : Math.round(done * 100.0 / total) + "%");

            if (it.getContractEnd() != null) {
                long days = ChronoUnit.DAYS.between(LocalDate.now(), it.getContractEnd());
                vo.setContractDaysLeft(days);
                vo.setContractStatus(days < 0 ? "expired" : (days <= 90 ? "expiring" : "normal"));
            } else {
                vo.setContractStatus("normal");
            }
            vos.add(vo);
        }
        return vos;
    }
}
