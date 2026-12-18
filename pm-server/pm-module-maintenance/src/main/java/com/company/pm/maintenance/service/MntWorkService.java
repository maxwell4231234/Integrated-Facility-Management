package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.query.CellStat;
import com.company.pm.maintenance.dto.query.GroupStat;
import com.company.pm.maintenance.dto.query.MonthRow;
import com.company.pm.maintenance.dto.request.WorkSaveRequest;
import com.company.pm.maintenance.dto.vo.AttachVo;
import com.company.pm.maintenance.dto.vo.CellVo;
import com.company.pm.maintenance.dto.vo.DashboardVo;
import com.company.pm.maintenance.dto.vo.DispatchVo;
import com.company.pm.maintenance.dto.vo.MatrixRowVo;
import com.company.pm.maintenance.dto.vo.MatrixVo;
import com.company.pm.maintenance.dto.vo.MntWorkLogVo;
import com.company.pm.maintenance.dto.vo.WorkVo;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.entity.MntWork;
import com.company.pm.maintenance.entity.MntWorkAttach;
import com.company.pm.maintenance.excel.DispatchExportRow;
import com.company.pm.maintenance.mapper.MntItemMapper;
import com.company.pm.maintenance.mapper.MntWorkAttachMapper;
import com.company.pm.maintenance.mapper.MntWorkMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 作业：年度维保计划（矩阵）、月度维保计划（派工单）、现场登记、附件。
 * 三者读同一批 mnt_work 数据，改一处其它地方立刻一致。
 */
@Service
public class MntWorkService {

    private final MntWorkMapper workMapper;
    private final MntWorkAttachMapper attachMapper;
    private final MntItemMapper itemMapper;
    private final MntScheduleService scheduleService;
    private final FileStorageService storageService;
    private final MntWorkLogService workLogService;

    public MntWorkService(MntWorkMapper workMapper, MntWorkAttachMapper attachMapper, MntItemMapper itemMapper,
                          MntScheduleService scheduleService, FileStorageService storageService,
                          MntWorkLogService workLogService) {
        this.workMapper = workMapper;
        this.attachMapper = attachMapper;
        this.itemMapper = itemMapper;
        this.scheduleService = scheduleService;
        this.storageService = storageService;
        this.workLogService = workLogService;
    }

    // ---------------------------------------------------------------- 年度矩阵

    public MatrixVo matrix(Integer year, String system, String mode, Integer active, String keyword) {
        int y = year == null ? LocalDate.now().getYear() : year;
        LocalDate today = LocalDate.now();

        LambdaQueryWrapper<MntItem> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(system), MntItem::getSystem, system)
                .eq(StringUtils.hasText(mode), MntItem::getMode, mode)
                .eq(active != null, MntItem::getActive, active);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like(MntItem::getName, kw).or().like(MntItem::getContent, kw).or().like(MntItem::getOwner, kw));
        }
        w.orderByAsc(MntItem::getSystem).orderByAsc(MntItem::getId);
        List<MntItem> items = itemMapper.selectList(w);

        Map<String, CellStat> cellMap = new HashMap<>();
        for (CellStat c : workMapper.selectCellStats(y, today)) {
            cellMap.put(c.getItemId() + "#" + c.getMonth(), c);
        }
        // 一格可能有两次作业（如半月维保 + 季度维保），周期组合成「半月/季度」
        Map<String, List<String>> cycleMap = new HashMap<>();
        for (MonthRow r : workMapper.selectYearCycles(y)) {
            if (r.getCycleCode() == null) {
                continue;
            }
            cycleMap.computeIfAbsent(r.getItemId() + "#" + r.getMonth(), k -> new ArrayList<>())
                    .add(r.getCycleCode());
        }

        MatrixVo vo = matrixSummary(y, today);

        List<MatrixRowVo> rows = new ArrayList<>();
        for (MntItem it : items) {
            MatrixRowVo r = new MatrixRowVo();
            r.setItemId(it.getId());
            r.setName(it.getName());
            r.setSystem(it.getSystem());
            r.setSystemLabel(MntConstants.sysLabel(it.getSystem()));
            r.setMode(it.getMode());
            r.setModeLabel(MntConstants.modeLabel(it.getMode()));
            r.setCycle(it.getCycle());
            r.setCycleLabel(MntConstants.cycleLabel(it.getCycle()));
            r.setCycleShort(MntConstants.cycleShort(it.getCycle()));
            r.setContent(it.getContent());
            r.setOwner(it.getOwner());
            r.setVendor(it.getVendor());
            r.setContractNo(it.getContractNo());
            r.setRemark(it.getRemark());
            r.setActive(it.getActive());
            int rt = 0;
            int rd = 0;
            for (int m = 1; m <= 12; m++) {
                CellVo cell = cellOf(m, cellMap.get(it.getId() + "#" + m), cycleMap.get(it.getId() + "#" + m));
                rt += cell.getTotal();
                rd += cell.getDone();
                r.getCells().add(cell);
            }
            r.setPlanTotal(rt);
            r.setDoneTotal(rd);
            r.setRateLabel(rate(rd, rt));
            rows.add(r);
        }
        vo.setRows(rows);
        return vo;
    }

    /**
     * 年度汇总部分（总数 / 完成 / 延期 / 逾期 / 逐月 / 按系统 / 按执行方式），不查项目、不组装矩阵行。
     * 矩阵与概览共用；概览只用它，避免为了几个汇总数把全量项目与 12 个月格子都算一遍。
     */
    private MatrixVo matrixSummary(int y, LocalDate today) {
        MatrixVo vo = new MatrixVo();
        vo.setYear(y);
        CellStat total = workMapper.selectYearTotal(y, today);
        int t = total == null || total.getTotal() == null ? 0 : total.getTotal();
        int d = total == null || total.getDoneN() == null ? 0 : total.getDoneN();
        vo.setTotal(t);
        vo.setDone(d);
        vo.setDelayed(total == null || total.getDelayN() == null ? 0 : total.getDelayN());
        vo.setOverdue(total == null || total.getOverdueN() == null ? 0 : total.getOverdueN());
        vo.setRateLabel(rate(d, t));

        Map<Integer, int[]> byMonth = new HashMap<>();
        for (MonthRow r : workMapper.selectMonthTotals(y)) {
            byMonth.put(r.getMonth(), new int[]{nz(r.getTotalN()), nz(r.getDoneN())});
        }
        List<MatrixVo.MonthVo> months = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            int[] v = byMonth.getOrDefault(m, new int[]{0, 0});
            MatrixVo.MonthVo mv = new MatrixVo.MonthVo();
            mv.setMonth(m);
            mv.setTotal(v[0]);
            mv.setDone(v[1]);
            mv.setRateLabel(rate(v[1], v[0]));
            months.add(mv);
        }
        vo.setMonths(months);
        vo.setSystemStats(groupStats(workMapper.selectSystemStats(y), true));
        vo.setModeStats(groupStats(workMapper.selectModeStats(y), false));
        return vo;
    }

    private CellVo cellOf(int month, CellStat st, List<String> cycles) {
        CellVo cell = CellVo.of(month);
        if (st == null) {
            return cell;
        }
        int total = nz(st.getTotal());
        int done = nz(st.getDoneN());
        int delay = nz(st.getDelayN());
        int overdue = nz(st.getOverdueN());
        cell.setCode(st.getCycleCode());
        cell.setCodeLabel(MntConstants.cycleLabel(st.getCycleCode()));
        cell.setTotal(total);
        cell.setDone(done);
        cell.setHalf(MntConstants.CYCLE_HALF.equals(st.getCycleCode()));
        if (cycles != null) {
            cell.setCodes(new ArrayList<>(cycles));
        }
        // 格里直接写频次描述（半月/月度/季度/半年/年度）；一格两次时按次拼成「半月/季度」
        cell.setMark(freqLabel(st.getCycleCode(), cycles));
        if (done >= total && total > 0) {
            cell.setCls("done");
        } else if (delay > 0) {
            cell.setCls("delay");
        } else if (done > 0) {
            cell.setCls("part");
        } else if (overdue > 0) {
            cell.setCls("overdue");
        } else {
            cell.setCls("open");
        }
        return cell;
    }

    /** 一格的频次文字：按作业顺序把周期拼起来，如 半月/半月、半月/季度 */
    private static String freqLabel(String fallback, List<String> cycles) {
        if (cycles == null || cycles.isEmpty()) {
            return MntConstants.cycleShort(fallback);
        }
        List<String> labels = new ArrayList<>();
        for (String c : cycles) {
            String lb = MntConstants.cycleShort(c);
            if (StringUtils.hasText(lb)) {
                labels.add(lb);
            }
        }
        return labels.isEmpty() ? MntConstants.cycleShort(fallback) : String.join("/", labels);
    }

    private List<MatrixVo.GroupVo> groupStats(List<GroupStat> list, boolean bySystem) {
        List<MatrixVo.GroupVo> out = new ArrayList<>();
        for (GroupStat g : list) {
            MatrixVo.GroupVo vo = new MatrixVo.GroupVo();
            vo.setCode(g.getGrp());
            vo.setLabel(bySystem ? MntConstants.sysLabel(g.getGrp()) : MntConstants.modeLabel(g.getGrp()));
            vo.setTotal(nz(g.getTotalN()));
            vo.setDone(nz(g.getDoneN()));
            vo.setDelayed(nz(g.getDelayN()));
            vo.setRateLabel(rate(nz(g.getDoneN()), nz(g.getTotalN())));
            out.add(vo);
        }
        return out;
    }

    // ---------------------------------------------------------------- 月度维保计划

    public DispatchVo month(Integer year, Integer month, String system, String mode, String status, String keyword) {
        int y = year == null ? LocalDate.now().getYear() : year;
        Integer m = month == null ? LocalDate.now().getMonthValue() : month;
        List<MonthRow> rows = workMapper.selectMonthRows(y, m, system, mode, status, null, keyword);
        List<WorkVo> vos = rows.stream().map(this::toVo).collect(Collectors.toList());

        DispatchVo vo = new DispatchVo();
        vo.setYear(y);
        vo.setMonth(m);
        vo.setTitle(y + " 年 " + m + " 月维保计划");
        vo.setRows(vos);
        int done = (int) vos.stream().filter(x -> MntConstants.STATUS_DONE.equals(x.getStatus())).count();
        int cancel = (int) vos.stream().filter(x -> MntConstants.STATUS_CANCEL.equals(x.getStatus())).count();
        // 已取消作业不计入分母：总次数与未完成都不含 CANCEL
        int total = vos.size() - cancel;
        vo.setTotal(total);
        vo.setDone(done);
        vo.setCancel(cancel);
        vo.setPending(total - done);
        vo.setRateLabel(rate(done, total));
        return vo;
    }

    public List<WorkVo> dueSoon(Integer year, int days) {
        int y = year == null ? LocalDate.now().getYear() : year;
        return workMapper.selectDueRows(y, LocalDate.now().plusDays(days)).stream()
                .map(this::toVo).collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- 单条作业

    public WorkVo get(Long id) {
        MntWork work = workMapper.selectById(id);
        if (work == null) {
            throw BizException.notFound("作业不存在或已删除");
        }
        MntItem item = itemMapper.selectById(work.getItemId());
        WorkVo vo = toVo(work, item);
        Long attachCount = attachMapper.selectCount(new LambdaQueryWrapper<MntWorkAttach>()
                .eq(MntWorkAttach::getWorkId, id));
        vo.setAttachCount(attachCount == null ? 0 : attachCount.intValue());
        return vo;
    }

    /** 现场登记保存：状态有变化时必须命中状态机（见 transition） */
    @Transactional
    public void save(Long id, WorkSaveRequest req) {
        transition(id, MntConstants.WORK_ACT_SAVE, null, req);
    }

    /**
     * 作业状态统一入口：保存 / 完成 / 延期 / 撤销全部走这里。
     *
     * <p>规则：
     * - 目标状态与当前状态不同时必须命中 {@link MntConstants#WORK_TRANSITIONS}，否则 1001「作业状态不允许：X → Y」；
     * - 目标与当前相同：保存（SAVE）放行；完成/延期/撤销的专用入口要求状态确实变化，否则同样 1001；
     * - 每次成功动作写一条 mnt_work_log（操作人取登录态，前后状态与备注一起记）。
     *
     * @param action COMPLETE / DELAY / UNDO / SAVE；专用入口的 action 优先于 req.status
     * @param note   日志备注；为空时取 req.note
     */
    @Transactional
    public void transition(Long id, String action, String note, WorkSaveRequest req) {
        MntWork work = workMapper.selectById(id);
        if (work == null) {
            throw BizException.notFound("作业不存在或已删除");
        }
        WorkSaveRequest r = req == null ? new WorkSaveRequest() : req;
        String from = StringUtils.hasText(work.getStatus()) ? work.getStatus() : MntConstants.STATUS_PENDING;
        LocalDate oldDone = work.getDoneDate();

        String target;
        String logAction;
        switch (action == null ? "" : action) {
            case MntConstants.WORK_ACT_COMPLETE -> {
                target = MntConstants.STATUS_DONE;
                logAction = MntConstants.WORK_ACT_COMPLETE;
            }
            case MntConstants.WORK_ACT_DELAY -> {
                target = MntConstants.STATUS_DELAY;
                logAction = MntConstants.WORK_ACT_DELAY;
            }
            case MntConstants.WORK_ACT_UNDO -> {
                target = MntConstants.STATUS_PENDING;
                logAction = MntConstants.WORK_ACT_UNDO;
            }
            case MntConstants.WORK_ACT_SAVE -> {
                if (StringUtils.hasText(r.getStatus())) {
                    if (!MntConstants.isStatus(r.getStatus())) {
                        throw BizException.param("作业状态不合法");
                    }
                    target = r.getStatus();
                } else {
                    target = from;
                }
                logAction = target.equals(from) ? MntConstants.WORK_ACT_SAVE : actionOfTarget(target);
            }
            default -> throw BizException.param("未知的作业动作：" + action);
        }

        boolean changed = !target.equals(from);
        if (changed) {
            if (!MntConstants.canTransit(from, target)) {
                throw BizException.param("作业状态不允许：" + from + " → " + target);
            }
        } else if (!MntConstants.WORK_ACT_SAVE.equals(action)) {
            // 完成/延期/撤销专用入口必须真正发生流转（如对 DONE 再 complete、对 PENDING 调 undo）
            throw BizException.param("作业状态不允许：" + from + " → " + target);
        }

        AuditContext.setTargetId(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(get(id), 4000));

        work.setStatus(target);
        if (MntConstants.STATUS_DONE.equals(target)) {
            if (r.getDoneDate() != null) {
                work.setDoneDate(r.getDoneDate());
            } else if (MntConstants.STATUS_DONE.equals(from) && oldDone != null) {
                // 已完成的作业再保存：未显式传 doneDate 就保留原完成日期（S3-08）
                work.setDoneDate(oldDone);
            } else {
                // 首次转完成且没传日期 → 记今天
                work.setDoneDate(LocalDate.now());
            }
        } else if (r.getDoneDate() != null) {
            work.setDoneDate(r.getDoneDate());
        } else if (changed) {
            // 离开完成态（撤销/延期/取消）清掉完成日期
            work.setDoneDate(null);
        }
        if (r.getInspectorId() != null || r.getInspector() != null) {
            // 选了系统用户带 id，手填外部人员传 null → 把旧 inspector_id 清掉
            work.setInspectorId(r.getInspectorId());
        }
        if (r.getInspector() != null) {
            work.setInspector(r.getInspector());
        }
        if (r.getWorkOrder() != null) {
            work.setWorkOrder(r.getWorkOrder());
        }
        if (r.getNote() != null) {
            work.setNote(r.getNote());
        }
        workMapper.updateById(work);

        String logNote = StringUtils.hasText(note) ? note : r.getNote();
        workLogService.write(id, logAction, from, target, logNote);
    }

    /** 按目标状态反推保存时应该记的日志动作 */
    private static String actionOfTarget(String target) {
        return switch (target) {
            case MntConstants.STATUS_DONE -> MntConstants.WORK_ACT_COMPLETE;
            case MntConstants.STATUS_DELAY -> MntConstants.WORK_ACT_DELAY;
            case MntConstants.STATUS_CANCEL -> MntConstants.WORK_ACT_CANCEL;
            case MntConstants.STATUS_PENDING -> MntConstants.WORK_ACT_UNDO;
            default -> MntConstants.WORK_ACT_SAVE;
        };
    }

    /** 作业操作记录（按时间倒序） */
    public List<MntWorkLogVo> logs(Long workId) {
        return workLogService.logsOf(workId);
    }

    /**
     * 把某次作业挪到该月第 N 周（1-4）。保持原来的「星期偏移」，超出月末或周界则钳制。
     * 月度计划页的下拉用它改计划时间。
     */
    @Transactional
    public Map<String, Object> moveToWeek(Long id, int week) {
        if (week < 1 || week > 4) {
            throw BizException.param("计划周只能是第 1-4 周");
        }
        MntWork work = workMapper.selectById(id);
        if (work == null) {
            throw BizException.notFound("作业不存在或已删除");
        }
        if (MntConstants.STATUS_DONE.equals(work.getStatus())) {
            throw BizException.param("已完成的作业不能改计划周");
        }
        if (MntConstants.STATUS_CANCEL.equals(work.getStatus())) {
            throw BizException.param("已取消的作业不能改计划周");
        }
        LocalDate old = work.getPlanDate();
        if (old == null) {
            throw BizException.param("该作业没有计划日期");
        }
        if (work.getYear() == null || work.getMonth() == null
                || old.getYear() != work.getYear() || old.getMonthValue() != work.getMonth()) {
            throw BizException.param("作业计划日期不在所属年月内，不能改计划周");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(get(id), 4000));
        AuditContext.setTargetId(id);

        int len = YearMonth.of(old.getYear(), old.getMonthValue()).lengthOfMonth();
        int start = (week - 1) * 7 + 1;
        int end = week >= 4 ? len : Math.min(start + 6, len);
        int day = Math.min(start + (old.getDayOfMonth() - 1) % 7, end);
        LocalDate nd = LocalDate.of(old.getYear(), old.getMonthValue(), day);
        work.setPlanDate(nd);
        workMapper.updateById(work);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("planDate", nd.toString());
        res.put("planWeek", MntConstants.weekOfMonth(nd));
        res.put("planWeekLabel", MntConstants.weekNoLabel(nd));
        res.put("weekRange", MntConstants.weekRangeLabel(nd));
        return res;
    }

    /** 一键完成（手机端常用）：目标固定 DONE，忽略请求体里的 status */
    @Transactional
    public void complete(Long id, WorkSaveRequest req) {
        WorkSaveRequest r = req == null ? new WorkSaveRequest() : req;
        transition(id, MntConstants.WORK_ACT_COMPLETE, r.getNote(), r);
    }

    /** 一键延期：保持未完成、标记为延期；目标固定 DELAY */
    @Transactional
    public void delay(Long id, WorkSaveRequest req) {
        WorkSaveRequest r = req == null ? new WorkSaveRequest() : req;
        transition(id, MntConstants.WORK_ACT_DELAY, r.getNote(), r);
    }

    /** 撤销：回到未完成；仅 DONE / DELAY / CANCEL 可撤销 */
    @Transactional
    public void undo(Long id) {
        transition(id, MntConstants.WORK_ACT_UNDO, null, null);
    }

    // ---------------------------------------------------------------- 附件

    public List<AttachVo> attachments(Long workId) {
        return attachMapper.selectList(new LambdaQueryWrapper<MntWorkAttach>()
                        .eq(MntWorkAttach::getWorkId, workId)
                        .orderByDesc(MntWorkAttach::getId))
                .stream().map(this::toAttachVo).collect(Collectors.toList());
    }

    @Transactional
    public List<AttachVo> upload(Long workId, MultipartFile[] files, String kind) {
        MntWork work = workMapper.selectById(workId);
        if (work == null) {
            throw BizException.notFound("作业不存在或已删除");
        }
        String k = MntConstants.ATTACH_KINDS.containsKey(kind) ? kind : "photo";
        if (files != null) {
            for (MultipartFile f : files) {
                StoredFile sf = storageService.store(f, "maintenance", "work");
                MntWorkAttach a = new MntWorkAttach();
                a.setWorkId(workId);
                a.setItemId(work.getItemId());
                a.setFileName(sf.getOriginalName());
                a.setFilePath(sf.getRelPath());
                a.setFileType(sf.getExt());
                a.setFileSize(sf.getSize());
                a.setMd5(sf.getMd5());
                a.setKind(k);
                attachMapper.insert(a);
            }
        }
        return attachments(workId);
    }

    @Transactional
    public void deleteAttachment(Long attachId) {
        MntWorkAttach a = attachMapper.selectById(attachId);
        if (a == null) {
            throw BizException.notFound("附件不存在或已删除");
        }
        AuditContext.setBefore("{\"fileName\":\"" + a.getFileName() + "\"}");
        AuditContext.setTargetId(attachId);
        attachMapper.deleteById(attachId);
    }

    public MntWorkAttach getAttachment(Long attachId) {
        MntWorkAttach a = attachMapper.selectById(attachId);
        if (a == null) {
            throw BizException.notFound("附件不存在或已删除");
        }
        return a;
    }

    private AttachVo toAttachVo(MntWorkAttach a) {
        AttachVo vo = new AttachVo();
        vo.setId(a.getId());
        vo.setWorkId(a.getWorkId());
        vo.setFileName(a.getFileName());
        vo.setFileType(a.getFileType());
        vo.setFileSize(a.getFileSize());
        vo.setSizeLabel(AttachVo.sizeLabel(a.getFileSize()));
        vo.setKind(a.getKind());
        vo.setKindLabel(MntConstants.ATTACH_KINDS.getOrDefault(a.getKind(), a.getKind()));
        vo.setCreatedAt(a.getCreatedAt());
        vo.setPreviewUrl("/api/maintenance/work-attachments/" + a.getId() + "/preview");
        vo.setDownloadUrl("/api/maintenance/work-attachments/" + a.getId() + "/download");
        return vo;
    }

    // ---------------------------------------------------------------- 概览

    public DashboardVo dashboard(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        LocalDate today = LocalDate.now();
        MatrixVo matrix = matrixSummary(y, today);

        DashboardVo vo = new DashboardVo();
        vo.setYear(y);
        vo.setTotal(matrix.getTotal());
        vo.setDone(matrix.getDone());
        vo.setDelayed(matrix.getDelayed());
        vo.setOverdue(matrix.getOverdue());
        vo.setRateLabel(matrix.getRateLabel());
        vo.setMonths(matrix.getMonths());
        vo.setSystemStats(matrix.getSystemStats());
        vo.setModeStats(matrix.getModeStats());

        List<MntItem> items = itemMapper.selectList(new LambdaQueryWrapper<>());
        vo.setItemTotal(items.size());
        vo.setItemActive((int) items.stream().filter(i -> i.getActive() != null && i.getActive() == 1).count());
        vo.setItemOutsource((int) items.stream().filter(i -> MntConstants.MODE_OUT.equals(i.getMode())).count());

        List<DashboardVo.Contract> contracts = new ArrayList<>();
        LocalDate limit = today.plusDays(90);
        for (MntItem it : items) {
            if (it.getContractEnd() == null) {
                continue;
            }
            long days = java.time.temporal.ChronoUnit.DAYS.between(today, it.getContractEnd());
            // 只统计 0~90 天内到期：已过期的合同不算「即将到期」，否则过期几百天的也会混进提醒
            // （口径与合同台账 expiring 接口一致，两侧条数才能对上）
            if (days < 0) {
                continue;
            }
            if (it.getContractEnd().isAfter(limit)) {
                continue;
            }
            DashboardVo.Contract c = new DashboardVo.Contract();
            c.setItemId(it.getId());
            c.setName(it.getName());
            c.setVendor(it.getVendor());
            c.setContractNo(it.getContractNo());
            c.setContractEnd(it.getContractEnd());
            c.setDaysLeft(days);
            contracts.add(c);
        }
        contracts.sort(java.util.Comparator.comparing(DashboardVo.Contract::getContractEnd));
        vo.setExpiringContracts(contracts);
        vo.setItemExpiring(contracts.size());

        List<DashboardVo.Due> dues = new ArrayList<>();
        for (MonthRow r : workMapper.selectDueRows(y, today.plusDays(7))) {
            DashboardVo.Due due = new DashboardVo.Due();
            due.setId(r.getId());
            due.setItemName(r.getItemName());
            due.setSystem(r.getSystem());
            due.setSystemLabel(MntConstants.sysLabel(r.getSystem()));
            due.setPlanDate(r.getPlanDate());
            due.setStatus(r.getStatus());
            due.setStatusLabel(MntConstants.statusLabel(r.getStatus()));
            due.setMonth(r.getMonth());
            due.setSeqLabel(seqLabel(r.getSeq(), r.getHalf()));
            due.setOverdue(r.getPlanDate() != null && r.getPlanDate().isBefore(today));
            dues.add(due);
        }
        vo.setDueSoon(dues);
        return vo;
    }

    // ---------------------------------------------------------------- 导出

    public void exportMonth(Integer year, Integer month, HttpServletResponse response) {
        DispatchVo d = month(year, month, null, null, null, null);
        List<DispatchExportRow> rows = new ArrayList<>();
        int no = 0;
        for (WorkVo w : d.getRows()) {
            DispatchExportRow r = new DispatchExportRow();
            r.setNo(++no);
            // 计划周：第 N 周（01.08–01.14）
            String week = w.getPlanWeekLabel() == null ? "" : w.getPlanWeekLabel();
            if (StringUtils.hasText(w.getWeekRange())) {
                week = week + "（" + w.getWeekRange() + "）";
            }
            r.setPlanWeek(week);
            r.setName(w.getItemName());
            r.setSystem(w.getSystemLabel());
            r.setMode(w.getModeLabel());
            r.setContent(w.getContent());
            r.setOwner(w.getOwner());
            r.setNote(w.getNote());
            rows.add(r);
        }
        ExcelHelper.write(response, d.getTitle(), d.getMonth() + "月", DispatchExportRow.class, rows);
    }

    // ---------------------------------------------------------------- 转换

    private WorkVo toVo(MonthRow r) {
        WorkVo vo = new WorkVo();
        vo.setId(r.getId());
        fillWorkVo(vo, r.getYear(), r.getMonth(), r.getSeq(), r.getHalf(), r.getCycleCode(), r.getPlanDate(),
                r.getStatus(), r.getDoneDate(), r.getInspector(), r.getInspectorId(), r.getWorkOrder(), r.getNote());
        vo.setItemId(r.getItemId());
        vo.setItemName(r.getItemName());
        vo.setSystem(r.getSystem());
        vo.setSystemLabel(MntConstants.sysLabel(r.getSystem()));
        vo.setMode(r.getMode());
        vo.setModeLabel(MntConstants.modeLabel(r.getMode()));
        vo.setContent(r.getContent());
        vo.setOwner(r.getOwner());
        vo.setVendor(r.getVendor());
        vo.setContractNo(r.getContractNo());
        vo.setAttachCount(r.getAttachN() == null ? 0 : r.getAttachN());
        return vo;
    }

    private WorkVo toVo(MntWork w, MntItem item) {
        WorkVo vo = new WorkVo();
        vo.setId(w.getId());
        fillWorkVo(vo, w.getYear(), w.getMonth(), w.getSeq(), w.getHalf(), w.getCycleCode(), w.getPlanDate(),
                w.getStatus(), w.getDoneDate(), w.getInspector(), w.getInspectorId(), w.getWorkOrder(), w.getNote());
        if (item != null) {
            vo.setItemId(item.getId());
            vo.setItemName(item.getName());
            vo.setSystem(item.getSystem());
            vo.setSystemLabel(MntConstants.sysLabel(item.getSystem()));
            vo.setMode(item.getMode());
            vo.setModeLabel(MntConstants.modeLabel(item.getMode()));
            vo.setContent(item.getContent());
            vo.setOwner(item.getOwner());
            vo.setVendor(item.getVendor());
            vo.setContractNo(item.getContractNo());
            vo.setContractEnd(item.getContractEnd());
        }
        return vo;
    }

    /** 作业本体公共字段（日期/状态/维保人/工单/备注/是否逾期），两种来源共用 */
    private static void fillWorkVo(WorkVo vo, Integer year, Integer month, Integer seq, String half,
                                   String cycleCode, LocalDate planDate, String status, LocalDate doneDate,
                                   String inspector, Long inspectorId, String workOrder, String note) {
        vo.setYear(year);
        vo.setMonth(month);
        vo.setSeq(seq);
        vo.setHalf(half);
        vo.setSeqLabel(seqLabel(seq, half));
        vo.setCycleCode(cycleCode);
        vo.setCycleLabel(MntConstants.cycleLabel(cycleCode));
        vo.setPlanDate(planDate);
        vo.setWeekLabel(MntConstants.weekLabel(planDate));
        vo.setPlanWeek(MntConstants.weekOfMonth(planDate));
        vo.setPlanWeekLabel(MntConstants.weekNoLabel(planDate));
        vo.setWeekRange(MntConstants.weekRangeLabel(planDate));
        vo.setStatus(status);
        vo.setStatusLabel(MntConstants.statusLabel(status));
        vo.setDoneDate(doneDate);
        vo.setInspector(inspector);
        vo.setInspectorId(inspectorId);
        vo.setWorkOrder(workOrder);
        vo.setNote(note);
        vo.setOverdue(planDate != null && planDate.isBefore(LocalDate.now())
                && !MntConstants.STATUS_DONE.equals(status)
                && !MntConstants.STATUS_CANCEL.equals(status));
    }

    private static String seqLabel(Integer seq, String half) {
        if (StringUtils.hasText(half)) {
            return half;
        }
        return seq == null || seq <= 1 ? "" : String.valueOf(seq);
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static String rate(int done, int total) {
        if (total <= 0) {
            return "-";
        }
        return String.format(java.util.Locale.ROOT, "%.1f%%", done * 100.0 / total);
    }

    /** 月度按系统分组，前端打印用 */
    public Map<String, List<WorkVo>> monthGrouped(Integer year, Integer month, String system, String mode,
                                                  String status, String keyword) {
        Map<String, List<WorkVo>> map = new LinkedHashMap<>();
        for (WorkVo w : month(year, month, system, mode, status, keyword).getRows()) {
            map.computeIfAbsent(w.getSystemLabel(), k -> new ArrayList<>()).add(w);
        }
        return map;
    }

    /**
     * 单格改周期。
     *
     * <p>空 code / 空 codes 表示清空该月排程：清空属破坏性动作，必须走 {@code /schedule/cell/clear}（带管理密码），
     * 这里直接拒绝，避免绕过管理密码。
     */
    @Transactional
    public MntScheduleService.SlotWriteResult updateCell(Integer year, Long itemId, Integer month, String code,
                                                         List<String> codes, Boolean syncItemCycle) {
        if (year == null || itemId == null || month == null) {
            throw BizException.param("年度、项目、月份不能为空");
        }
        if (month < 1 || month > 12) {
            throw BizException.param("月份不合法：" + month);
        }
        MntItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw BizException.notFound("维保项目不存在或已删除");
        }
        if (StringUtils.hasText(code) && !MntConstants.isCycle(code)) {
            throw BizException.param("周期不合法：" + code);
        }
        List<String> combo = new ArrayList<>();
        if (codes != null) {
            for (String c : codes) {
                if (StringUtils.hasText(c)) {
                    if (!MntConstants.isCycle(c)) {
                        throw BizException.param("周期不合法：" + c);
                    }
                    combo.add(c);
                }
            }
        }
        if (combo.size() < 2 && !StringUtils.hasText(code)) {
            throw BizException.param("清空该月排程请使用清空格接口（需要管理密码）");
        }
        AuditContext.setTargetId(itemId);
        AuditContext.setBefore("{\"year\":" + year + ",\"month\":" + month + "}");
        MntScheduleService.SlotWriteResult res;
        if (combo.size() >= 2) {
            res = scheduleService.syncCellCodes(itemId, year, month, combo, item.getAnchorDay());
        } else {
            res = scheduleService.syncCell(itemId, year, month, code, item.getAnchorDay());
        }
        // 组合排程不改项目周期（一格两种频次，改项目周期会打架）
        if (Boolean.TRUE.equals(syncItemCycle) && StringUtils.hasText(code) && combo.size() < 2) {
            item.setCycle(code);
            itemMapper.updateById(item);
        }
        return res;
    }

    /**
     * 清空某月排程（管理密码保护入口）：只清空白未开始的 PENDING，DONE 与已登记作业保留并计入 kept。
     */
    @Transactional
    public MntScheduleService.SlotWriteResult clearCell(Integer year, Long itemId, Integer month) {
        if (year == null || itemId == null || month == null) {
            throw BizException.param("年度、项目、月份不能为空");
        }
        if (month < 1 || month > 12) {
            throw BizException.param("月份不合法：" + month);
        }
        MntItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw BizException.notFound("维保项目不存在或已删除");
        }
        AuditContext.setTargetId(itemId);
        AuditContext.setBefore("{\"year\":" + year + ",\"month\":" + month + "}");
        return scheduleService.syncCell(itemId, year, month, "", item.getAnchorDay());
    }
}
