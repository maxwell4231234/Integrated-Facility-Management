package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.maintenance.constant.MntConstants;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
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
        if (r.getStatus() == null || r.getStatus().isBlank()) {
            r.setStatus(MntConstants.REPORT_DRAFT);
        }
        if (r.getReportYear() == null) {
            r.setReportYear(LocalDate.now().getYear());
        }
        if (r.getReportMonth() == null) {
            r.setReportMonth(LocalDate.now().getMonthValue());
        }
        reportMapper.insert(r);
        return r.getId();
    }

    @Transactional
    public void update(Long id, ReportSaveRequest req) {
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        boolean sysChanged = !r.getSysCode().equals(req.getSysCode()) || !r.getTplCode().equals(req.getTplCode());
        // 年月变更要跟着搬报告包目录，否则按年月归档会错位（文件还在旧的 {yyyy}/{MM}/ 下）
        boolean ymChanged = (req.getReportYear() != null && !Objects.equals(r.getReportYear(), req.getReportYear()))
                || (req.getReportMonth() != null && !Objects.equals(r.getReportMonth(), req.getReportMonth()));

        applyTemplateSnapshot(r, req, sysChanged);
        fill(r, req);

        // 先搬文件、再写库：搬迁失败直接抛异常回滚，不会留下「库里是新年月、文件在旧目录」
        if (ymChanged) {
            bundleService.relocateForYearMonth(r, r.getReportYear(), r.getReportMonth());
        }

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
        r.setStatus(status);
        reportMapper.updateById(r);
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
        if (req.getStatus() != null && !req.getStatus().isBlank()) {
            r.setStatus(req.getStatus());
        }
        r.setSeq(req.getSeq());
        r.setDevNo(req.getDevNo());
        r.setDevName(req.getDevName());
        r.setDevModel(req.getDevModel());
        r.setDevLoc(req.getDevLoc());
        r.setCareTime(req.getCareTime());
        r.setOwner(req.getOwner());
        r.setVendor(req.getVendor());
        r.setWorker(req.getWorker());
        if (req.getMaterials() != null) {
            r.setMaterials(req.getMaterials());
        }
        r.setTestRun(req.getTestRun());
        r.setRemark(req.getRemark());
        r.setExtraItems(req.getExtraItems());
        if (req.getItemsText() != null && !req.getItemsText().isBlank()) {
            r.setItemsText(req.getItemsText());
        }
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
    }

    private ReportVo toVo(MntReport r) {
        ReportVo vo = new ReportVo();
        org.springframework.beans.BeanUtils.copyProperties(r, vo);
        vo.setStatusLabel(MntConstants.reportStatusLabel(r.getStatus()));
        vo.setItems(splitLines(r.getItemsText()));
        return vo;
    }

    private static List<String> splitLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split("\\R")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
