package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.ReportItem;
import com.company.pm.maintenance.dto.query.ReportQuery;
import com.company.pm.maintenance.dto.request.ReportSaveRequest;
import com.company.pm.maintenance.dto.vo.ReportTplVo;
import com.company.pm.maintenance.dto.vo.ReportVo;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.entity.MntReport;
import com.company.pm.maintenance.entity.MntWork;
import com.company.pm.maintenance.mapper.MntItemMapper;
import com.company.pm.maintenance.mapper.MntReportMapper;
import com.company.pm.maintenance.mapper.MntWorkMapper;
import com.company.pm.maintenance.support.CareTimeParser;
import com.company.pm.maintenance.support.ReportItemConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 维保报告：列表、详情、保存、删除、状态流转，以及从维保作业预填。
 *
 * 报告文本存库；照片、项目 json、导出 pdf 落在报告包目录里（见 ReportBundleService），
 * 按报告的业务年月分年/月组织。photo_pages 只存页结构与照片说明文字。
 */
@Service
public class MntReportService {

    private static final Logger log = LoggerFactory.getLogger(MntReportService.class);

    private final MntReportMapper reportMapper;
    private final MntReportTplService tplService;
    private final MntWorkMapper workMapper;
    private final MntItemMapper itemMapper;
    private final ReportBundleService bundleService;

    public MntReportService(MntReportMapper reportMapper, MntReportTplService tplService,
                            MntWorkMapper workMapper, MntItemMapper itemMapper,
                            ReportBundleService bundleService) {
        this.reportMapper = reportMapper;
        this.tplService = tplService;
        this.workMapper = workMapper;
        this.itemMapper = itemMapper;
        this.bundleService = bundleService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<ReportVo> page(ReportQuery q) {
        LambdaQueryWrapper<MntReport> w = new LambdaQueryWrapper<>();
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(x -> x.like(MntReport::getDevNo, k)
                    .or().like(MntReport::getDevName, k)
                    .or().like(MntReport::getDevLoc, k)
                    .or().like(MntReport::getSeq, k)
                    .or().like(MntReport::getWorker, k));
        }
        if (q.getSysCode() != null && !q.getSysCode().isBlank()) {
            w.eq(MntReport::getSysCode, q.getSysCode());
        }
        if (q.getYear() != null) {
            w.eq(MntReport::getReportYear, q.getYear());
        }
        if (q.getMonth() != null) {
            w.eq(MntReport::getReportMonth, q.getMonth());
        }
        if (q.getStatus() != null && !q.getStatus().isBlank()) {
            w.eq(MntReport::getStatus, q.getStatus());
        }
        if (q.getWorkId() != null) {
            w.eq(MntReport::getWorkId, q.getWorkId());
        }
        w.orderByDesc(MntReport::getReportYear).orderByDesc(MntReport::getReportMonth)
                .orderByDesc(MntReport::getId);

        Page<MntReport> p = reportMapper.selectPage(q.toPage(), w);
        List<ReportVo> list = p.getRecords().stream().map(this::toVo).toList();
        return PageResult.of(list, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public ReportVo get(Long id) {
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        return toVo(r);
    }

    /** 报告列表筛选项：设备系统 + 出现过的年度 */
    public Map<String, Object> options() {
        List<Map<String, String>> systems = new ArrayList<>();
        for (ReportTplVo t : tplService.list()) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("code", t.getSysCode());
            m.put("name", t.getSysName());
            systems.add(m);
        }
        List<Integer> years = reportMapper.selectList(new LambdaQueryWrapper<MntReport>()
                        .select(MntReport::getReportYear)
                        .isNotNull(MntReport::getReportYear)
                        .groupBy(MntReport::getReportYear)
                        .orderByDesc(MntReport::getReportYear))
                .stream().map(MntReport::getReportYear).distinct().toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("systems", systems);
        out.put("years", years);
        out.put("statuses", MntConstants.REPORT_STATUS_LABELS);
        return out;
    }

    // ---------------------------------------------------------------- 保存

    @Transactional
    public Long create(ReportSaveRequest req) {
        MntReport r = new MntReport();
        applyTemplateSnapshot(r, req);
        fill(r, req);
        // 新建固定草稿；状态只能经定稿/撤回接口改变（fill 不再接受请求里的 status）
        r.setStatus(MntConstants.REPORT_DRAFT);
        if (r.getReportYear() == null) {
            r.setReportYear(LocalDate.now().getYear());
        }
        if (r.getReportMonth() == null) {
            r.setReportMonth(LocalDate.now().getMonthValue());
        }
        reportMapper.insert(r);
        return r.getId();
    }

    /**
     * 保存报告：DB 事务里只写报告字段与 report_year/report_month，<b>不搬文件、不改 bundle_path /
     * 照片路径</b>。事务提交后再单独小事务按「bundle_path 中的 {yyyy}/{MM} 是否等于报告年月」
     * 决定是否搬迁报告包 —— 旧 version 触发 1009 回滚时文件与库都停在旧目录；搬迁失败下次保存自愈。
     */
    @Transactional
    public void update(Long id, ReportSaveRequest req) {
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        // 定稿锁定：DONE 状态只能先撤回（reopen）再改，行级保存一律拒绝
        if (MntConstants.REPORT_DONE.equals(r.getStatus())) {
            throw BizException.param("报告已定稿，请先撤回再修改");
        }
        boolean sysChanged = !r.getSysCode().equals(req.getSysCode()) || !r.getTplCode().equals(req.getTplCode());

        applyTemplateSnapshot(r, req, sysChanged);
        fill(r, req);

        // 用「前端打开时持有的版本」做条件更新。若不回传则沿用刚读到的版本（退化为无保护）。
        // 关键点：不能用 selectById 刚拿到的 version 去比 —— 那样永远是同一份，冲突永远不触发。
        if (req.getVersion() != null) {
            r.setVersion(req.getVersion());
        }

        int rows = reportMapper.updateById(r);
        if (rows == 0) {
            // 乐观锁命中：别人先保存了，version 已变。绝不能静默覆盖，否则用户以为存上了、
            // 实际内容被丢掉。抛 conflict（1009），前端据此提示「已被他人修改」。
            throw BizException.conflict("这份报告已被他人修改，请刷新页面后重新编辑");
        }

        // 事务提交后再搬报告包（独立小事务写新路径）；搬迁异常只记日志，不把已提交的保存变成报错
        Runnable relocate = () -> {
            try {
                bundleService.relocateIfNeeded(id);
            } catch (RuntimeException e) {
                log.warn("报告 {} 保存后按年月迁移报告包失败（下次保存自愈）：{}", id, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    relocate.run();
                }
            });
        } else {
            relocate.run();
        }
    }

    @Transactional
    public void delete(Long id) {
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        // 先清报告包（照片 + json + pdf），再删台账；文件删不掉只记日志，不影响删除结果
        bundleService.deleteBundle(r);
        reportMapper.deleteById(id);
    }

    @Transactional
    public void changeStatus(Long id, String status) {
        if (!MntConstants.REPORT_STATUS_LABELS.containsKey(status)) {
            throw BizException.param("状态只能是 DRAFT 或 DONE");
        }
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        AuditContext.setTargetId(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(Map.of("status", r.getStatus() == null ? "" : r.getStatus()), 4000));
        r.setStatus(status);
        reportMapper.updateById(r);
        AuditContext.setAfter(JsonUtils.toJsonQuietly(Map.of("status", status), 4000));
    }

    /** 定稿：草稿 → 已定稿（审计 action=finalize） */
    @Transactional
    public void finalizeReport(Long id) {
        changeStatus(id, MntConstants.REPORT_DONE);
    }

    /** 撤回：已定稿 → 草稿（审计 action=reopen） */
    @Transactional
    public void reopenReport(Long id) {
        changeStatus(id, MntConstants.REPORT_DRAFT);
    }

    /** 复制一份（照片不复制：新报告第一次上传照片时会建自己的报告包目录） */
    @Transactional
    public Long duplicate(Long id) {
        MntReport src = reportMapper.selectById(id);
        if (src == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        MntReport r = new MntReport();
        org.springframework.beans.BeanUtils.copyProperties(src, r);
        r.setId(null);
        r.setStatus(MntConstants.REPORT_DRAFT);
        r.setVersion(null);
        // 报告包目录跟着 id 走，复制出来的必须重新生成，否则两份报告会共用同一个目录
        r.setBundlePath(null);
        // 照片页结构与审核/归档痕迹属于原报告，不清会跟着复制进新草稿；设备信息与检查项保留
        r.setPhotoPages(null);
        r.setArchiveDept(null);
        r.setArchiveDate(null);
        r.setArchiver(null);
        r.setReviewer(null);
        r.setOppo(0);
        r.setOppoReviewer(null);
        r.setReviewDate(null);
        r.setCreatedAt(null);
        r.setCreatedBy(null);
        r.setUpdatedAt(null);
        r.setUpdatedBy(null);
        reportMapper.insert(r);
        return r.getId();
    }

    // ---------------------------------------------------------------- 从作业预填

    /**
     * 从一条维保作业生成报告草稿的初始值：模板按项目所属系统自动匹配，
     * 设备信息由前端再调设备台账接口补齐（本模块不依赖设备模块）。
     */
    public Map<String, Object> prefillByWork(Long workId) {
        MntWork work = workMapper.selectById(workId);
        if (work == null) {
            throw BizException.notFound("维保作业不存在");
        }
        MntItem item = itemMapper.selectById(work.getItemId());

        String mntSystem = item == null ? "OTHER" : item.getSystem();
        ReportTplVo tpl = tplService.matchByMntSystem(mntSystem);
        ReportTplVo.Cat cat = tpl == null || tpl.getCats().isEmpty() ? null : tpl.getCats().get(0);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("workId", work.getId());
        out.put("itemId", work.getItemId());
        out.put("eqpId", item == null ? null : item.getEqpId());
        out.put("itemName", item == null ? "" : item.getName());
        out.put("mntSystem", mntSystem);
        out.put("planDate", work.getPlanDate() == null ? null : work.getPlanDate().toString());
        out.put("cycleCode", work.getCycleCode());
        out.put("cycleLabel", MntConstants.cycleLabel(work.getCycleCode()));
        out.put("inspector", work.getInspector());
        out.put("owner", item == null ? "" : item.getOwner());
        out.put("vendor", item == null ? "" : item.getVendor());

        out.put("tplMatched", tpl != null);
        if (tpl != null) {
            out.put("sysCode", tpl.getSysCode());
            out.put("sysName", tpl.getSysName());
            out.put("titlePrefix", tpl.getShortName());
            out.put("docNo", tpl.getDocNo());
            out.put("docVersion", tpl.getDocVersion());
            out.put("effDate", tpl.getEffDate());
            out.put("tplCode", cat == null ? "" : cat.getCatCode());
            out.put("tplName", cat == null ? "" : cat.getCatName());
            out.put("careType", cat == null ? "" : cat.getCatName());
            out.put("materials", cat == null ? "" : cat.getMaterials());
            out.put("itemsText", cat == null ? "" : cat.getItems());
            out.put("items", cat == null ? List.of() : ReportItemConverter.fromText(cat.getItems(), null));
        } else {
            // 没匹配到模板：系统/类别留空，前端提示手动选择，不再套第一个模板
            out.put("sysCode", "");
            out.put("sysName", "");
            out.put("titlePrefix", "");
            out.put("docNo", "");
            out.put("docVersion", "");
            out.put("effDate", "");
            out.put("tplCode", "");
            out.put("tplName", "");
            out.put("careType", "");
            out.put("materials", "");
            out.put("itemsText", "");
            out.put("items", List.of());
        }

        // 保养时间：按计划日期生成「3.02」这种写法，落库前用户可改
        if (work.getPlanDate() != null) {
            LocalDate d = work.getPlanDate();
            out.put("careTime", String.format("%d.%02d", d.getMonthValue(), d.getDayOfMonth()));
        }
        // 报告月份/年度跟计划日期走
        out.put("reportYear", work.getYear());
        out.put("reportMonth", work.getMonth());
        return out;
    }

    // ---------------------------------------------------------------- 内部

    /** 模板字段快照：新建或换模板时刷新；同模板保存时保留原有编号（历史报告不被新模板改写） */
    private void applyTemplateSnapshot(MntReport r, ReportSaveRequest req) {
        applyTemplateSnapshot(r, req, true);
    }

    private void applyTemplateSnapshot(MntReport r, ReportSaveRequest req, boolean refresh) {
        ReportTplVo tpl = tplService.getByCode(req.getSysCode());
        if (tpl == null) {
            throw BizException.param("设备系统模板不存在：" + req.getSysCode());
        }
        ReportTplVo.Cat cat = tpl.getCats().stream()
                .filter(c -> c.getCatCode().equals(req.getTplCode()))
                .findFirst()
                .orElseThrow(() -> BizException.param("保养类别不存在：" + req.getTplCode()));

        r.setSysCode(tpl.getSysCode());
        r.setSysName(tpl.getSysName());
        r.setTplCode(cat.getCatCode());
        r.setTplName(cat.getCatName());
        if (refresh || r.getDocNo() == null || r.getDocNo().isBlank()) {
            r.setDocNo(tpl.getDocNo());
            r.setDocVersion(tpl.getDocVersion());
            r.setEffDate(tpl.getEffDate());
        }
        if (r.getTitlePrefix() == null || r.getTitlePrefix().isBlank()) {
            r.setTitlePrefix(tpl.getShortName());
        }
        // 检查项快照：前端没传就用模板当前内容
        if (req.getItemsText() == null || req.getItemsText().isBlank()) {
            r.setItemsText(cat.getItems());
        }
        // 保养类别名称与材料：新建时用模板兜底
        if (req.getMaterials() == null || req.getMaterials().isBlank()) {
            r.setMaterials(cat.getMaterials());
        }
        r.setCareType(cat.getCatName());
    }

    private void fill(MntReport r, ReportSaveRequest req) {
        r.setTitlePrefix(req.getTitlePrefix());
        // 年月允许不传（局部保存场景）：不传就保持原值，别把已有报告的年月清空
        if (req.getReportYear() != null) {
            r.setReportYear(req.getReportYear());
        }
        if (req.getReportMonth() != null) {
            r.setReportMonth(req.getReportMonth());
        }
        // 不复写 status：新建固定 DRAFT，定稿/撤回只能走 finalize / reopen
        r.setSeq(req.getSeq());
        r.setDevNo(req.getDevNo());
        r.setDevName(req.getDevName());
        r.setDevModel(req.getDevModel());
        r.setDevLoc(req.getDevLoc());
        r.setCareTime(req.getCareTime());
        r.setOwner(req.getOwner());
        r.setVendor(req.getVendor());
        // 先按「旧姓名 vs 新姓名」判断维保人有没有换，再覆盖 worker，否则比较永远是相等
        fillWorkerId(r, req);
        r.setWorker(req.getWorker());
        if (req.getMaterials() != null) {
            r.setMaterials(req.getMaterials());
        }
        r.setTestRun(req.getTestRun());
        r.setRemark(req.getRemark());
        fillCareTime(r, req);
        r.setArchiveDept(req.getArchiveDept());
        r.setArchiveDate(req.getArchiveDate());
        r.setArchiver(req.getArchiver());
        r.setReviewer(req.getReviewer());
        r.setOppo(req.getOppo() == null ? 0 : req.getOppo());
        r.setOppoReviewer(req.getOppoReviewer());
        r.setReviewDate(req.getReviewDate());
        r.setPhotoPages(req.getPhotoPages());
        r.setWorkId(req.getWorkId());
        r.setItemId(req.getItemId());
        r.setEqpId(req.getEqpId());
        resolveItems(r, req);
    }

    /**
     * 检查项落库：以结构化 items 为真源，同时生成两个兼容视图。
     *
     * <p>优先级：{@code req.items} → {@code itemsText + extraItems}（旧前端）→ 库里已有的 json（局部保存）
     * → 模板文本（新建兜底）。
     *
     * <p>双写为什么这么分：{@code items_text} 只放模板项、{@code extra_items} 只放补充项，
     * 合起来才是全部。这样回滚到旧 jar 后，旧编辑器「模板项区 + 补充项区」与回滚前完全一致，
     * 且旧编辑器保存时也按同样的拆分回传，读写闭环不会重复。
     */
    private void resolveItems(MntReport r, ReportSaveRequest req) {
        List<ReportItem> items;
        if (req.getItems() != null) {
            try {
                items = ReportItemConverter.normalize(req.getItems());
            } catch (IllegalArgumentException e) {
                throw BizException.param(e.getMessage());
            }
        } else if (hasText(req.getItemsText()) || hasText(req.getExtraItems())) {
            items = ReportItemConverter.fromText(req.getItemsText(), req.getExtraItems());
        } else if (hasText(r.getItemsJson())) {
            items = ReportItemConverter.fromJson(r.getItemsJson());
        } else {
            items = ReportItemConverter.fromText(r.getItemsText(), null);
        }
        r.setItemsJson(ReportItemConverter.toJson(items));
        r.setItemsText(ReportItemConverter.namesOf(items, ReportItem.SOURCE_TPL));
        r.setExtraItems(ReportItemConverter.namesOf(items, ReportItem.SOURCE_EXTRA));
    }

    /**
     * 保养时间：传了结构化时间就用它，否则按 care_time 文本解析。
     * care_time 为 null（局部保存没带这个字段）时保持原值，不能被悄悄清掉。
     */
    private void fillCareTime(MntReport r, ReportSaveRequest req) {
        if (req.getCareStartAt() != null) {
            r.setCareStartAt(req.getCareStartAt());
            r.setCareEndAt(req.getCareEndAt());
            return;
        }
        if (req.getCareTime() != null) {
            CareTimeParser.Range range = CareTimeParser.parse(req.getCareTime(), r.getReportYear());
            r.setCareStartAt(range == null ? null : range.start());
            r.setCareEndAt(range == null ? null : range.end());
        }
    }

    /**
     * 维保人 id：前端从人员列表里选中就传；只改了姓名没传 id，说明换了人，
     * 旧的 id 已经不对应当前姓名，必须清掉，否则统计会把工单算到别人头上。
     */
    private void fillWorkerId(MntReport r, ReportSaveRequest req) {
        if (req.getWorkerId() != null) {
            r.setWorkerId(req.getWorkerId());
        } else if (!Objects.equals(r.getWorker(), req.getWorker())) {
            r.setWorkerId(null);
        }
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private ReportVo toVo(MntReport r) {
        ReportVo vo = new ReportVo();
        org.springframework.beans.BeanUtils.copyProperties(r, vo);
        vo.setStatusLabel(MntConstants.reportStatusLabel(r.getStatus()));
        vo.setItems(itemsOf(r));
        return vo;
    }

    /** 读检查项：json 坏了或迁移器还没跑过时退回文本视图，保证报告永远打得开 */
    private static List<ReportItem> itemsOf(MntReport r) {
        List<ReportItem> items = ReportItemConverter.fromJson(r.getItemsJson());
        if (!items.isEmpty()) {
            return items;
        }
        return ReportItemConverter.fromText(r.getItemsText(), r.getExtraItems());
    }
}
