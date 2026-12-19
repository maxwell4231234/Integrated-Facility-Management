package com.company.pm.project.service;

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
import com.company.pm.system.service.JobLogService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.project.constant.PrjConstants;
import com.company.pm.project.dto.query.ProjectQuery;
import com.company.pm.project.dto.request.ProgressAdjustRequest;
import com.company.pm.project.dto.request.ProgressReportRequest;
import com.company.pm.project.dto.request.ProjectSaveRequest;
import com.company.pm.project.dto.vo.DashboardVo;
import com.company.pm.project.dto.vo.DocVo;
import com.company.pm.project.dto.vo.ProgressVo;
import com.company.pm.project.dto.vo.ProjectDashStat;
import com.company.pm.project.dto.vo.ProjectVo;
import com.company.pm.project.entity.PrjArchive;
import com.company.pm.project.entity.PrjProgress;
import com.company.pm.project.entity.PrjProject;
import com.company.pm.project.excel.ProjectExportRow;
import com.company.pm.project.mapper.PrjArchiveMapper;
import com.company.pm.project.mapper.PrjProgressMapper;
import com.company.pm.project.mapper.PrjProjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
 * 工程施工台账。
 *
 * 三张表的关系：prj_project（工程）1—N prj_progress（进度上报）、1—N prj_archive（施工资料）。
 * - 进度只增不减：普通上报必须 >= 当前进度，回退走 adjustProgress（管理密码 + 原因留痕）。
 * - 每次进度上报（含回退调整）生成一次版本归档，versionNo 取该工程的上报次数，保证版本号连续。
 * - 逾期与「长期未更新」都是实时判定，不落库，避免忘记刷新就看不到。
 */
@Service
public class PrjProjectService {

    private static final Logger log = LoggerFactory.getLogger(PrjProjectService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final PrjProjectMapper projectMapper;
    private final PrjProgressMapper progressMapper;
    private final PrjArchiveMapper archiveMapper;
    private final SeqService seqService;
    private final ArchiveService archiveService;
    private final FileStorageService storageService;
    private final JobLogService jobLogService;

    public PrjProjectService(PrjProjectMapper projectMapper, PrjProgressMapper progressMapper,
                             PrjArchiveMapper archiveMapper, SeqService seqService,
                             ArchiveService archiveService, FileStorageService storageService,
                             JobLogService jobLogService) {
        this.projectMapper = projectMapper;
        this.progressMapper = progressMapper;
        this.archiveMapper = archiveMapper;
        this.seqService = seqService;
        this.archiveService = archiveService;
        this.storageService = storageService;
        this.jobLogService = jobLogService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<ProjectVo> page(ProjectQuery q) {
        Page<PrjProject> p = projectMapper.selectPage(q.toPage(), wrapper(q));
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 导出用：不分页，上限 2000 条 */
    public List<PrjProject> listAll(ProjectQuery q) {
        return projectMapper.selectPage(new Page<>(1, 2000, false), wrapper(q)).getRecords();
    }

    private LambdaQueryWrapper<PrjProject> wrapper(ProjectQuery q) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<PrjProject> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(PrjProject::getProjectNo, kw)
                    .or().like(PrjProject::getName, kw)
                    .or().like(PrjProject::getContractor, kw)
                    .or().like(PrjProject::getOwner, kw));
        }
        w.eq(StringUtils.hasText(q.getType()), PrjProject::getType, q.getType());
        w.eq(StringUtils.hasText(q.getStatus()), PrjProject::getStatus, q.getStatus());

        // 逾期：计划完工日已过且未完工（等价于 PrjConstants.overdue 的 SQL 版）
        if (Boolean.TRUE.equals(q.getOverdue())) {
            w.notIn(PrjProject::getStatus, PrjConstants.CLOSED_STATUSES)
                    .isNotNull(PrjProject::getPlanEndDate)
                    .lt(PrjProject::getPlanEndDate, today);
        }

        // 资料不全：必备类别没凑齐（缺任意一类即算），与列表「缺 N 项」、概览「资料不全」同一口径。
        // 用「已具备的必备类别数 < 必备类别总数」表达，比 NOT EXISTS 更准确（NOT EXISTS 只覆盖一份都没有的情况）。
        if (Boolean.TRUE.equals(q.getDocGap())) {
            w.apply("(SELECT COUNT(DISTINCT a.category) FROM prj_archive a WHERE a.project_id = prj_project.id "
                    + "AND a.deleted = 0 AND a.category IN (" + requiredCategorySql() + ")) < "
                    + PrjConstants.REQUIRED_CATEGORIES.size());
        }

        w.ge(q.getProgressFrom() != null, PrjProject::getProgress, q.getProgressFrom());
        w.le(q.getProgressTo() != null, PrjProject::getProgress, q.getProgressTo());
        w.ge(q.getPlanEndFrom() != null, PrjProject::getPlanEndDate, q.getPlanEndFrom());
        w.le(q.getPlanEndTo() != null, PrjProject::getPlanEndDate, q.getPlanEndTo());
        w.ge(q.getStartFrom() != null, PrjProject::getStartDate, q.getStartFrom());
        w.le(q.getStartTo() != null, PrjProject::getStartDate, q.getStartTo());

        // 未完工在前 → 计划完工日早的在前 → 同一天新项目在前。
        // plan_end_date 为空的用 CASE 压到最后（H2/MySQL 的 ASC 都会把 NULL 排最前）。
        w.last("ORDER BY CASE WHEN status = 'DONE' THEN 1 ELSE 0 END, "
                + "CASE WHEN plan_end_date IS NULL THEN 1 ELSE 0 END, plan_end_date ASC, id DESC");
        return w;
    }

    public PrjProject getEntity(Long id) {
        PrjProject p = projectMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("工程不存在或已删除");
        }
        return p;
    }

    public ProjectVo get(Long id) {
        return toVos(List.of(getEntity(id))).get(0);
    }

    /** 编号：GC-2026-001，按年递增、不跨日重置 */
    public String nextProjectNo() {
        int year = LocalDate.now().getYear();
        long seq = seqService.next("prj_project_no:" + year, LocalDate.of(year, 1, 1));
        return String.format("GC-%d-%03d", year, seq);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(ProjectSaveRequest req) {
        String no = StringUtils.hasText(req.getProjectNo()) ? req.getProjectNo().trim() : nextProjectNo();
        checkNoUnique(no, null);
        validate(req);
        PrjProject p = new PrjProject();
        apply(p, req);
        if (p.getAmount() == null) {
            p.setAmount(BigDecimal.ZERO);
        }
        p.setProjectNo(no);
        int progress = req.getProgress() == null ? 0 : req.getProgress();
        // 进度已 100% 时不能还停在施工前状态（规划/招标/准备）；施工中则自动落「已完工」
        if (progress >= 100 && StringUtils.hasText(req.getStatus())
                && PrjConstants.isPreStart(req.getStatus())) {
            throw BizException.param("进度已到 100%，状态不能是「" + PrjConstants.statusLabel(req.getStatus()) + "」");
        }
        p.setProgress(progress);
        p.setStatus(resolveStatus(req.getStatus(), progress, null));
        boolean closed = PrjConstants.isClosed(p.getStatus());
        LocalDate today = LocalDate.now();
        if (closed) {
            // 建档即为已完工 / 已验收：进度按 100% 落，避免「已验收 0%」；补一条 100% 进度记录保持口径一致
            p.setProgress(100);
            p.setActualEndDate(req.getPlanEndDate() == null ? today : req.getPlanEndDate());
            if (p.getStartDate() == null) {
                p.setStartDate(today);
            }
            p.setLastReportDate(today);
        }
        projectMapper.insert(p);
        if (closed) {
            PrjProgress r = new PrjProgress();
            r.setProjectId(p.getId());
            r.setReportDate(today);
            r.setProgress(100);
            r.setNote("建档即为「" + PrjConstants.statusLabel(p.getStatus()) + "」，进度自动置 100%");
            r.setSubmittedBy(p.getOwner());
            r.setRollbackFlag(0);
            progressMapper.insert(r);
        }
        AuditContext.setTargetId(p.getId());
        archiveQuietly(p.getId(), "create");
        return p.getId();
    }

    @Transactional
    public void update(Long id, ProjectSaveRequest req) {
        PrjProject p = getEntity(id);
        String no = StringUtils.hasText(req.getProjectNo()) ? req.getProjectNo().trim() : p.getProjectNo();
        checkNoUnique(no, id);
        validate(req);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(p)).get(0), 4000));
        AuditContext.setTargetId(id);

        // 统一状态机：非终态只能向前推进；已完工只能升已验收；已验收终态不可降
        String wanted = req.getStatus();
        if (StringUtils.hasText(wanted)) {
            if (!PrjConstants.MANUAL_STATUSES.contains(wanted)) {
                throw BizException.param("状态不合法：" + wanted);
            }
            assertTransition(p.getStatus(), wanted, "manual");
        }
        // 金额也走脱敏：无金额权限的用户拿到的 amount 为 null，PUT 未传 amount 时保留原值而非清零
        BigDecimal oldAmount = p.getAmount();
        apply(p, req);
        if (req.getAmount() == null) {
            p.setAmount(oldAmount == null ? BigDecimal.ZERO : oldAmount);
        }
        p.setProjectNo(no);
        if (StringUtils.hasText(wanted)) {
            // 手工标记已完工 / 已验收：进度必须同步到 100%，否则台账会出现「已验收 20%」的矛盾数据
            int cur = p.getProgress() == null ? 0 : p.getProgress();
            if (PrjConstants.isClosed(wanted) && cur < 100) {
                closeByHand(p, id, wanted);
            }
            p.setStatus(wanted);
            if (PrjConstants.isClosed(wanted) && p.getActualEndDate() == null) {
                p.setActualEndDate(LocalDate.now());
            }
        }
        RowGuard.updated(projectMapper.updateById(p), "工程已被他人修改，请刷新后重试");
        archiveQuietly(id, "update");
    }

    /** 手工结项：补一条 100% 的进度记录，保持「progress = 最近一次上报进度」的口径 */
    private void closeByHand(PrjProject p, Long id, String wanted) {
        LocalDate date = LocalDate.now();
        PrjProgress r = new PrjProgress();
        r.setProjectId(id);
        r.setReportDate(date);
        r.setProgress(100);
        r.setNote("状态手工改为「" + PrjConstants.statusLabel(wanted) + "」，进度自动置 100%");
        r.setSubmittedBy(p.getOwner());
        r.setRollbackFlag(0);
        progressMapper.insert(r);
        p.setProgress(100);
        if (p.getStartDate() == null) {
            p.setStartDate(date);
        }
        if (p.getActualEndDate() == null) {
            p.setActualEndDate(date);
        }
        p.setLastReportDate(date);
    }

    /**
     * 验收：已完工（DONE）→ 已验收（ACCEPTED）。
     * 独立入口避免让前端为了改一个状态回传整张表单（无金额权限的用户拿不到明文 amount，回传会丢金额）。
     * 验收后为终态：状态与进度都不能再回退。
     */
    @Transactional
    public void accept(Long id) {
        PrjProject p = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(p)).get(0), 4000));
        AuditContext.setTargetId(id);
        if (PrjConstants.STATUS_ACCEPTED.equals(p.getStatus())) {
            throw BizException.param("工程已验收，无需重复验收");
        }
        if (!PrjConstants.STATUS_DONE.equals(p.getStatus())) {
            throw BizException.param("只有已完工的工程才能验收，当前状态为「"
                    + PrjConstants.statusLabel(p.getStatus()) + "」");
        }
        assertTransition(p.getStatus(), PrjConstants.STATUS_ACCEPTED, "manual");
        if (p.getProgress() == null || p.getProgress() < 100) {
            closeByHand(p, id, PrjConstants.STATUS_ACCEPTED);
        }
        p.setStatus(PrjConstants.STATUS_ACCEPTED);
        if (p.getActualEndDate() == null) {
            p.setActualEndDate(LocalDate.now());
        }
        RowGuard.updated(projectMapper.updateById(p), "工程已被他人修改，请刷新后重试");
        archiveQuietly(id, "accept");
    }

    @Transactional
    public void delete(Long id) {
        PrjProject p = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(p)).get(0), 4000));
        AuditContext.setTargetId(id);
        // 只删台账：文件按 MD5 内容寻址共享，物理文件交给 FileGcService 统一回收
        archiveMapper.deleteByProject(id);
        progressMapper.deleteByProject(id);
        projectMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 进度上报

    /**
     * 上报进度：只能递增。写完回写项目的 progress / lastReportDate / status / actualEndDate，
     * 并生成一次版本归档（versionNo = 该工程上报次数）。
     */
    @Transactional
    public Map<String, Object> reportProgress(Long id, ProgressReportRequest req) {
        PrjProject p = getEntity(id);
        validateReportDate(req.getReportDate(), p.getStartDate(), "上报日期");
        int cur = p.getProgress() == null ? 0 : p.getProgress();
        int next = req.getProgress();
        if (next < cur) {
            throw BizException.conflict("进度不能回退（当前 " + cur + "% → 上报 " + next
                    + "%）；如确需回退请使用「进度调整」（需管理密码）");
        }
        AuditContext.setBefore("{\"progress\":" + cur + "}");
        AuditContext.setTargetId(id);

        List<String> photos = validatePhotos(id, req.getPhotoPaths());
        PrjProgress r = new PrjProgress();
        r.setProjectId(id);
        r.setReportDate(req.getReportDate());
        r.setProgress(next);
        r.setNote(req.getNote());
        r.setPhotoPaths(photos.isEmpty() ? null : String.join(",", photos));
        r.setSubmittedBy(StringUtils.hasText(req.getSubmittedBy()) ? req.getSubmittedBy() : p.getOwner());
        r.setRollbackFlag(0);
        progressMapper.insert(r);

        applyProgress(p, next, req.getReportDate(), false);
        RowGuard.updated(projectMapper.updateById(p), "工程已被他人修改，请刷新后重试");

        int versionNo = nextArchiveVersion(id);
        String archived = archiveQuietly(id, "progress", versionNo);

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("reportId", r.getId());
        ret.put("progress", p.getProgress());
        ret.put("status", p.getStatus());
        ret.put("statusLabel", PrjConstants.statusLabel(p.getStatus()));
        ret.put("lastReportDate", p.getLastReportDate());
        ret.put("versionNo", versionNo);
        ret.put("archived", archived);
        ret.put("message", "进度已更新到 " + p.getProgress() + "%");
        return ret;
    }

    /**
     * 进度回退 / 修正：必须过管理密码（接口注解），原因必填，落库 rollbackFlag=1 留痕。
     * 回退到 100 以下时，已完工的工程会退回「施工中」并清空实际完工日。
     */
    @Transactional
    public Map<String, Object> adjustProgress(Long id, ProgressAdjustRequest req) {
        PrjProject p = getEntity(id);
        int cur = p.getProgress() == null ? 0 : p.getProgress();
        int next = req.getProgress();
        AuditContext.setBefore("{\"progress\":" + cur + "}");
        AuditContext.setTargetId(id);

        LocalDate date = req.getReportDate() == null ? LocalDate.now() : req.getReportDate();
        validateReportDate(date, p.getStartDate(), "调整日期");
        PrjProgress r = new PrjProgress();
        r.setProjectId(id);
        r.setReportDate(date);
        r.setProgress(next);
        r.setNote("进度调整：" + cur + "% → " + next + "%");
        r.setSubmittedBy(p.getOwner());
        r.setRollbackFlag(1);
        r.setRollbackReason(req.getReason().trim());
        progressMapper.insert(r);

        applyProgress(p, next, date, true);
        RowGuard.updated(projectMapper.updateById(p), "工程已被他人修改，请刷新后重试");
        // updateById 默认忽略 null 字段，回退清空实际完工日必须显式 set null
        if (p.getActualEndDate() == null) {
            RowGuard.updated(projectMapper.update(null, new LambdaUpdateWrapper<PrjProject>()
                    .eq(PrjProject::getId, id)
                    .set(PrjProject::getActualEndDate, null)), "工程已被他人修改，请刷新后重试");
        }

        int versionNo = nextArchiveVersion(id);
        String archived = archiveQuietly(id, "adjust", versionNo);

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("reportId", r.getId());
        ret.put("progress", p.getProgress());
        ret.put("status", p.getStatus());
        ret.put("statusLabel", PrjConstants.statusLabel(p.getStatus()));
        ret.put("versionNo", versionNo);
        ret.put("archived", archived);
        ret.put("message", "进度已回退到 " + p.getProgress() + "%");
        return ret;
    }

    /** 进度历史（按上报日期倒序，同日按 id 倒序） */
    public List<ProgressVo> progresses(Long projectId) {
        getEntity(projectId);
        return progressOf(projectId).stream()
                .sorted(Comparator.comparing(PrjProgress::getReportDate).reversed()
                        .thenComparing(PrjProgress::getId, Comparator.reverseOrder()))
                .map(this::toProgressVo)
                .collect(Collectors.toList());
    }

    /**
     * 回写项目的派生字段。
     *
     * @param rollback true = 管理密码调整（允许把 DONE 退回 DOING）；false = 普通上报（只前进）
     */
    private void applyProgress(PrjProject p, int progress, LocalDate reportDate, boolean rollback) {
        String from = p.getStatus();
        String trigger = rollback ? "adjust" : "progress";
        p.setProgress(progress);
        LocalDate cur = p.getLastReportDate();
        if (cur == null || reportDate.isAfter(cur)) {
            p.setLastReportDate(reportDate);
        }
        if (progress >= 100) {
            // 已验收保持已验收（不得降回已完工）；其余（施工前/施工中/已完工）落已完工
            String target = PrjConstants.STATUS_ACCEPTED.equals(from)
                    ? PrjConstants.STATUS_ACCEPTED : PrjConstants.STATUS_DONE;
            assertTransition(from, target, trigger);
            p.setStatus(target);
            if (PrjConstants.STATUS_DONE.equals(target) && p.getActualEndDate() == null) {
                p.setActualEndDate(reportDate);
            }
            return;
        }
        // 进度不足 100：已验收为终态禁止回退；已完工只有管理回退能退回施工中
        if (PrjConstants.isClosed(from)) {
            if (PrjConstants.STATUS_ACCEPTED.equals(from)) {
                throw BizException.conflict("工程已验收为终态，不能回退进度");
            }
            if (!rollback) {
                throw BizException.conflict("工程已完工或已验收，进度只能保持 100%");
            }
            assertTransition(from, PrjConstants.STATUS_DOING, trigger);
            p.setStatus(PrjConstants.STATUS_DOING);
            p.setActualEndDate(null);
            return;
        }
        // 规划中 / 招标中 / 准备中，一旦有进度就进入施工中
        if (PrjConstants.isPreStart(from) && progress > 0) {
            assertTransition(from, PrjConstants.STATUS_DOING, trigger);
            p.setStatus(PrjConstants.STATUS_DOING);
        }
        if (p.getStartDate() == null && progress > 0) {
            p.setStartDate(reportDate);
        }
    }

    /**
     * 上报/调整日期校验（S6-03）：不允许未来日期，也不允许早于开工日（未填开工日不限制）。
     * 补录历史进度允许（只限制上限今天），同一天补录旧日期不改变 lastReportDate 的最大值口径。
     */
    private void validateReportDate(LocalDate date, LocalDate startDate, String label) {
        LocalDate today = LocalDate.now();
        if (date.isAfter(today)) {
            throw BizException.param(label + "不能晚于今天（" + today.format(DAY) + "）");
        }
        if (startDate != null && date.isBefore(startDate)) {
            throw BizException.param(label + "不能早于开工日期（" + startDate.format(DAY) + "）");
        }
    }

    /** 状态机守卫：非法迁移统一 1001，提示当前状态与原因 */
    private void assertTransition(String from, String to, String trigger) {
        if (PrjConstants.canTransit(from, to, trigger)) {
            return;
        }
        String fromLabel = PrjConstants.statusLabel(from);
        String toLabel = PrjConstants.statusLabel(to);
        if ("manual".equals(trigger)) {
            if (PrjConstants.STATUS_ACCEPTED.equals(from)) {
                throw BizException.param("工程已验收为终态，不能改为「" + toLabel + "」");
            }
            if (PrjConstants.STATUS_DONE.equals(from)) {
                throw BizException.param("工程已完工，只能变更为「已验收」，不能改为「" + toLabel
                        + "」；如需退回施工请先做进度回退");
            }
            throw BizException.param("工程状态不能从「" + fromLabel + "」回退为「" + toLabel + "」，只能按流程向前推进");
        }
        if (PrjConstants.STATUS_ACCEPTED.equals(from)) {
            throw BizException.conflict("工程已验收为终态，不能回退进度");
        }
        throw BizException.param("工程状态不能从「" + fromLabel + "」变更为「" + toLabel + "」");
    }

    // ---------------------------------------------------------------- 现场照片

    /**
     * 上报前校验现场照片归属（S5-07）：
     * 最多 6 张、路径去重、必须落在本模块 photo 目录前缀下、扩展名属于图片白名单、
     * 文件确实已上传、且该物理路径未被其他工程占用。
     */
    private List<String> validatePhotos(Long projectId, List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> paths = new LinkedHashSet<>();
        for (String s : raw) {
            if (StringUtils.hasText(s)) {
                paths.add(s.trim());
            }
        }
        if (paths.isEmpty()) {
            return List.of();
        }
        if (paths.size() > 6) {
            throw BizException.param("现场照片最多 6 张，当前 " + paths.size() + " 张");
        }
        String prefix = PrjConstants.MODULE + "/photo/";
        Set<String> allowedExt = Set.of("jpg", "jpeg", "png", "webp");
        for (String path : paths) {
            if (!path.startsWith(prefix) || path.contains("..") || path.contains("\\")) {
                throw BizException.param("现场照片路径不合法：" + path);
            }
            String ext = FileStorageService.extOf(path);
            if (!allowedExt.contains(ext)) {
                throw BizException.param("现场照片格式不支持：" + (ext.isEmpty() ? "无扩展名" : ext));
            }
            Path file;
            try {
                file = storageService.resolve(path);
            } catch (RuntimeException e) {
                throw BizException.param("现场照片路径不合法：" + path);
            }
            if (!Files.exists(file)) {
                throw BizException.param("现场照片文件不存在，请重新上传：" + path);
            }
            if (progressMapper.countPhotoUsedByOthers(projectId, path) > 0) {
                throw BizException.param("该照片已被其他工程引用，不能重复使用");
            }
        }
        return new ArrayList<>(paths);
    }

    /** 上传现场照片：只落存储并返回相对路径，等上报时再随 photoPaths 落库（避免半成品数据） */
    public Map<String, Object> uploadPhoto(Long projectId, MultipartFile file) {
        getEntity(projectId);
        StoredFile stored = storageService.store(file, PrjConstants.MODULE, "photo");
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("path", stored.getRelPath());
        ret.put("name", stored.getOriginalName());
        ret.put("size", stored.getSize());
        return ret;
    }

    /**
     * 读取现场照片。必须校验该路径确实挂在本工程的某次上报里，
     * 避免拿着任意相对路径读到别的工程或别的模块的文件。
     */
    public PrjProject photoOwner(Long projectId, String path) {
        PrjProject p = getEntity(projectId);
        if (!StringUtils.hasText(path)) {
            throw BizException.param("缺少照片路径");
        }
        boolean owned = progressOf(projectId).stream()
                .anyMatch(r -> splitPaths(r.getPhotoPaths()).contains(path));
        if (!owned) {
            throw BizException.forbidden("该照片不属于此工程");
        }
        return p;
    }

    // ---------------------------------------------------------------- 施工资料

    public List<DocVo> docs(Long projectId) {
        getEntity(projectId);
        return docsOf(projectId).stream().map(this::toDocVo).collect(Collectors.toList());
    }

    /** 资料缺口：必备类别里没有任何资料文件的那些（返回类别编码） */
    public List<String> missingCategories(Long projectId) {
        Set<String> present = docsOf(projectId).stream()
                .map(PrjArchive::getCategory).collect(Collectors.toSet());
        return PrjConstants.REQUIRED_CATEGORIES.stream()
                .filter(c -> !present.contains(c)).collect(Collectors.toList());
    }

    @Transactional
    public DocVo uploadDoc(Long projectId, String category, MultipartFile file, String remark) {
        PrjProject p = getEntity(projectId);
        if (!PrjConstants.isDocCategory(category)) {
            throw BizException.param("资料类别不合法：" + category);
        }
        AuditContext.setTargetId(projectId);
        StoredFile stored = storageService.store(file, PrjConstants.MODULE, "doc");
        PrjArchive d = new PrjArchive();
        d.setProjectId(projectId);
        d.setCategory(category);
        d.setFileName(stored.getOriginalName());
        d.setFilePath(stored.getRelPath());
        d.setFileSize(stored.getSize());
        d.setRequiredFlag(PrjConstants.isRequiredCategory(category) ? 1 : 0);
        d.setRemark(remark);
        archiveMapper.insert(d);
        AuditContext.setTargetId(d.getId());
        AuditContext.setAfter(auditDocSnapshot(d));
        log.info("工程 {} 上传资料 {}/{}", p.getProjectNo(), category, stored.getOriginalName());
        return toDocVo(d);
    }

    public PrjArchive docEntity(Long projectId, Long docId) {
        getEntity(projectId);
        PrjArchive d = archiveMapper.selectById(docId);
        if (d == null || !Objects.equals(d.getProjectId(), projectId)) {
            throw BizException.notFound("资料不存在或不属于该工程");
        }
        return d;
    }

    @Transactional
    public void deleteDoc(Long projectId, Long docId) {
        PrjArchive d = docEntity(projectId, docId);
        AuditContext.setBefore("{\"fileName\":\"" + d.getFileName() + "\"}");
        AuditContext.setTargetId(docId);
        // 只逻辑删资料行；物理文件由 FileGcService 按引用回收（同内容可能被其他资料/工程共用）
        archiveMapper.deleteById(docId);
        AuditContext.setAfter("{\"docId\":" + docId + ",\"deleted\":true}");
    }

    private String auditDocSnapshot(PrjArchive d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docId", d.getId());
        m.put("projectId", d.getProjectId());
        m.put("category", d.getCategory());
        m.put("fileName", d.getFileName());
        m.put("fileSize", d.getFileSize());
        return JsonUtils.toJsonQuietly(m, 4000);
    }

    // ---------------------------------------------------------------- 概览

    /**
     * 概览（S6-03）：全部走 SQL 聚合，SQL 次数固定（统计 1 + 资料缺口 1 + 类型分组 1 +
     * 逾期/停滞清单各 1 + 清单批量补资料类别/上报次数各 2），不随工程数量增长。
     * 口径：total 含全部状态；open = 非 DONE/ACCEPTED；avgProgress 只算未结项工程；
     * overdueList / staleList 各 Top20，其余字段口径与 PrjConstants 一致。
     */
    public DashboardVo dashboard() {
        LocalDate today = LocalDate.now();
        LocalDate staleBefore = today.minusDays(PrjConstants.STALE_DAYS);
        ProjectDashStat s = projectMapper.selectDashStat(today, staleBefore);
        if (s == null) {
            s = new ProjectDashStat();
        }

        DashboardVo vo = new DashboardVo();
        vo.setTotal(nvl(s.getTotal()));
        vo.setPlanning(nvl(s.getPlanning()));
        vo.setBidding(nvl(s.getBidding()));
        vo.setPreparing(nvl(s.getPreparing()));
        vo.setDoing(nvl(s.getDoing()));
        vo.setDone(nvl(s.getDone()));
        vo.setAccepted(nvl(s.getAccepted()));
        vo.setOverdue(nvl(s.getOverdue()));
        vo.setStale(nvl(s.getStale()));
        vo.setDocGap(projectMapper.countDocGap(PrjConstants.REQUIRED_CATEGORIES,
                PrjConstants.REQUIRED_CATEGORIES.size()));
        vo.setAmountTotal(s.getAmountTotal() == null ? BigDecimal.ZERO : s.getAmountTotal());
        vo.setAmountOpen(s.getAmountOpen() == null ? BigDecimal.ZERO : s.getAmountOpen());

        long openCount = nvl(s.getOpenCount());
        long progressSum = nvl(s.getProgressSum());
        vo.setAvgProgress(openCount == 0 ? 0 : Math.round((float) progressSum / openCount));

        List<DashboardVo.TypeStat> types = new ArrayList<>(projectMapper.selectTypeStats());
        for (DashboardVo.TypeStat ts : types) {
            String code = ts.getType() == null ? "" : ts.getType();
            ts.setType(code);
            ts.setTypeLabel(PrjConstants.typeLabel(code));
            if (ts.getAmount() == null) {
                ts.setAmount(BigDecimal.ZERO);
            }
        }
        // 固定按 PrjConstants.TYPES 的顺序展示，未知类型排最后
        List<String> order = new ArrayList<>(PrjConstants.TYPES.keySet());
        types.sort(Comparator.comparingInt((DashboardVo.TypeStat ts) -> {
            int idx = order.indexOf(ts.getType());
            return idx < 0 ? Integer.MAX_VALUE : idx;
        }).thenComparing(DashboardVo.TypeStat::getType));
        vo.setByType(types);

        // 清单单独 limit 查询，只对 Top20 做 VO 转换（批量补资料类别/上报次数，仍为固定 SQL）
        vo.setOverdueList(toVos(projectMapper.selectOverdueTop(today)));
        vo.setStaleList(toVos(projectMapper.selectStaleTop(staleBefore)));
        return vo;
    }

    private static long nvl(Long v) {
        return v == null ? 0L : v;
    }

    // ---------------------------------------------------------------- 导出 / 归档

    public void export(ProjectQuery q, HttpServletResponse response) {
        List<ProjectExportRow> rows = buildRows(listAll(q));
        ExcelHelper.write(response, "工程台账", "工程台账", ProjectExportRow.class, rows);
        try {
            archive(rows, "export", archiveService.nextVersionNo(
                    ModuleCode.PROJECT.getCode(), "prj_project", 0L), 0L);
        } catch (Exception e) {
            log.warn("工程导出台账归档失败：{}", e.getMessage());
            recordArchiveFailure("export", 0L, e);
        }
    }

    public List<ProjectExportRow> buildRows(List<PrjProject> list) {
        Map<Long, Set<String>> catMap = docCategoriesOf(list.stream().map(PrjProject::getId).collect(Collectors.toList()));
        LocalDate today = LocalDate.now();
        List<ProjectExportRow> rows = new ArrayList<>();
        int no = 0;
        for (PrjProject p : list) {
            ProjectExportRow r = new ProjectExportRow();
            r.setNo(++no);
            r.setProjectNo(p.getProjectNo());
            r.setName(p.getName());
            r.setType(PrjConstants.typeLabel(p.getType()));
            r.setContractor(nvl(p.getContractor()));
            r.setOwner(nvl(p.getOwner()));
            // 同合同：导出不走 Jackson，脱敏要在这里单独判
            r.setOwnerPhone(Mask.textCell("project", MaskType.PHONE, p.getOwnerPhone(), "/"));
            r.setAmount(Mask.amountCell("project", p.getAmount(), "***"));
            r.setStartDate(p.getStartDate() == null ? "/" : p.getStartDate().format(DAY));
            r.setPlanEndDate(p.getPlanEndDate() == null ? "/" : p.getPlanEndDate().format(DAY));
            r.setActualEndDate(p.getActualEndDate() == null ? "/" : p.getActualEndDate().format(DAY));
            int prog = p.getProgress() == null ? 0 : p.getProgress();
            r.setProgress(prog + "%");
            r.setStatus(PrjConstants.statusLabel(p.getStatus()));
            int od = PrjConstants.overdueDays(p.getStatus(), p.getPlanEndDate(), today);
            r.setOverdueDays(od > 0 ? od + " 天" : "/");
            Set<String> present = catMap.getOrDefault(p.getId(), Set.of());
            List<String> miss = PrjConstants.REQUIRED_CATEGORIES.stream()
                    .filter(c -> !present.contains(c)).map(PrjConstants::docCategoryLabel).collect(Collectors.toList());
            r.setDocStatus(miss.isEmpty() ? "资料齐全" : "缺 " + miss.size() + " 项：" + String.join("、", miss));
            r.setRemark(StringUtils.hasText(p.getRemark()) ? p.getRemark() : "/");
            rows.add(r);
        }
        return rows;
    }

    /** 单工程归档（create / update）：版本号按 (module, objectType, objectId) 递增（D-A） */
    private String archiveQuietly(Long projectId, String trigger) {
        return archiveQuietly(projectId, trigger, nextArchiveVersion(projectId));
    }

    private int nextArchiveVersion(Long projectId) {
        return archiveService.nextVersionNo(ModuleCode.PROJECT.getCode(), "prj_project", projectId);
    }

    private String archiveQuietly(Long projectId, String trigger, int versionNo) {
        try {
            PrjProject p = projectMapper.selectById(projectId);
            if (p == null) {
                return null;
            }
            return archive(buildRows(List.of(p)), trigger, versionNo, projectId);
        } catch (Exception e) {
            log.warn("工程归档失败 id={} trigger={}：{}", projectId, trigger, e.getMessage());
            recordArchiveFailure(trigger, projectId, e);
            return null;
        }
    }

    private void recordArchiveFailure(String trigger, Long projectId, Exception e) {
        try {
            jobLogService.recordFailure("project-archive", trigger,
                    "module=project objectType=prj_project objectId=" + projectId
                            + " trigger=" + trigger + " error=" + e.getMessage());
        } catch (Exception logErr) {
            log.warn("写归档失败任务日志失败：{}", logErr.getMessage());
        }
    }

    private String archive(List<ProjectExportRow> rows, String trigger, int versionNo, Long objectId) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        EasyExcel.write(bos, ProjectExportRow.class).sheet("工程台账").doWrite(rows);
        String name = rows.isEmpty() ? "工程台账"
                : safe(rows.get(0).getProjectNo()) + "_" + safe(rows.get(0).getName());
        var result = archiveService.archive(new ArchiveCommand()
                .setModuleCode(ModuleCode.PROJECT.getCode())
                .setObjectType("prj_project")
                .setObjectId(objectId == null ? 0L : objectId)
                .setVersionNo(Math.max(1, versionNo))
                .setFileName(name)
                .setExt("xlsx")
                .setContent(bos.toByteArray())
                .setTriggerType(trigger));
        return result == null ? null : result.getFileName();
    }

    // ---------------------------------------------------------------- 内部

    private void validate(ProjectSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("工程名称不能为空");
        }
        if (req.getStartDate() != null && req.getPlanEndDate() != null
                && req.getStartDate().isAfter(req.getPlanEndDate())) {
            throw BizException.param("开工日期不能晚于计划完工日期");
        }
        if (req.getAmount() != null && req.getAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw BizException.param("工程金额不能为负数");
        }
        if (StringUtils.hasText(req.getType()) && !PrjConstants.isType(req.getType())) {
            throw BizException.param("工程类型不合法：" + req.getType());
        }
        if (StringUtils.hasText(req.getStatus()) && !PrjConstants.isStatus(req.getStatus())) {
            throw BizException.param("状态不合法：" + req.getStatus());
        }
    }

    private void apply(PrjProject p, ProjectSaveRequest req) {
        p.setName(req.getName().trim());
        p.setType(PrjConstants.isType(req.getType()) ? req.getType() : PrjConstants.TYPE_RENOVATE);
        p.setContractor(req.getContractor());
        p.setOwner(req.getOwner());
        p.setOwnerPhone(req.getOwnerPhone());
        if (req.getAmount() != null) {
            p.setAmount(req.getAmount());
        }
        p.setStartDate(req.getStartDate());
        p.setPlanEndDate(req.getPlanEndDate());
        p.setRemark(req.getRemark());
    }

    /** 新增时的状态推导：没指定就按进度判断；进度 100% 时非终态统一落已完工 */
    private String resolveStatus(String wanted, int progress, String fallback) {
        if (StringUtils.hasText(wanted) && PrjConstants.MANUAL_STATUSES.contains(wanted)) {
            if (progress >= 100 && !PrjConstants.isClosed(wanted)) {
                return PrjConstants.STATUS_DONE;
            }
            return wanted;
        }
        if (progress >= 100) {
            return PrjConstants.STATUS_DONE;
        }
        if (progress > 0) {
            return PrjConstants.STATUS_DOING;
        }
        return fallback == null ? PrjConstants.STATUS_PLANNING : fallback;
    }

    /** 编号唯一性：含已删除工程（软删行仍占唯一键，编号不可复用） */
    private void checkNoUnique(String no, Long excludeId) {
        long cnt = projectMapper.countByNo(no, excludeId == null ? -1L : excludeId);
        if (cnt > 0) {
            throw BizException.conflict("工程编号 " + no + " 已存在（含已删除工程，编号不可复用）");
        }
    }

    private List<PrjProgress> progressOf(Long projectId) {
        return progressMapper.selectList(new LambdaQueryWrapper<PrjProgress>()
                .eq(PrjProgress::getProjectId, projectId)
                .orderByAsc(PrjProgress::getReportDate));
    }

    private long progressCount(Long projectId) {
        Long c = progressMapper.selectCount(new LambdaQueryWrapper<PrjProgress>()
                .eq(PrjProgress::getProjectId, projectId));
        return c == null ? 0 : c;
    }

    private List<PrjArchive> docsOf(Long projectId) {
        return archiveMapper.selectList(new LambdaQueryWrapper<PrjArchive>()
                .eq(PrjArchive::getProjectId, projectId)
                .orderByAsc(PrjArchive::getCategory)
                .orderByDesc(PrjArchive::getId));
    }

    /** 批量取「工程 → 已上传的资料类别集合」，避免列表 N+1 */
    private Map<Long, Set<String>> docCategoriesOf(List<Long> projectIds) {
        Map<Long, Set<String>> map = new HashMap<>();
        if (projectIds == null || projectIds.isEmpty()) {
            return map;
        }
        for (PrjArchive d : archiveMapper.selectList(new LambdaQueryWrapper<PrjArchive>()
                .select(PrjArchive::getProjectId, PrjArchive::getCategory)
                .in(PrjArchive::getProjectId, projectIds))) {
            map.computeIfAbsent(d.getProjectId(), k -> new HashSet<>()).add(d.getCategory());
        }
        return map;
    }

    private Map<Long, Long> reportCountsOf(List<Long> projectIds) {
        Map<Long, Long> map = new HashMap<>();
        if (projectIds == null || projectIds.isEmpty()) {
            return map;
        }
        for (PrjProgress r : progressMapper.selectList(new LambdaQueryWrapper<PrjProgress>()
                .select(PrjProgress::getProjectId)
                .in(PrjProgress::getProjectId, projectIds))) {
            map.merge(r.getProjectId(), 1L, Long::sum);
        }
        return map;
    }

    public List<ProjectVo> toVos(List<PrjProject> list) {
        return toVos(list, docCategoriesOf(list.stream().map(PrjProject::getId).collect(Collectors.toList())));
    }

    private List<ProjectVo> toVos(List<PrjProject> list, Map<Long, Set<String>> catMap) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        LocalDate today = LocalDate.now();
        List<Long> ids = list.stream().map(PrjProject::getId).collect(Collectors.toList());
        Map<Long, Long> reportCounts = reportCountsOf(ids);
        List<ProjectVo> vos = new ArrayList<>();
        for (PrjProject p : list) {
            ProjectVo vo = new ProjectVo();
            vo.setId(p.getId());
            vo.setProjectNo(p.getProjectNo());
            vo.setName(p.getName());
            vo.setType(p.getType());
            vo.setTypeLabel(PrjConstants.typeLabel(p.getType()));
            vo.setContractor(p.getContractor());
            vo.setOwner(p.getOwner());
            vo.setOwnerPhone(p.getOwnerPhone());
            vo.setAmount(p.getAmount());
            vo.setStartDate(p.getStartDate());
            vo.setPlanEndDate(p.getPlanEndDate());
            vo.setActualEndDate(p.getActualEndDate());
            vo.setRangeLabel(PrjConstants.rangeLabel(p.getStartDate(), p.getPlanEndDate()));
            vo.setProgress(p.getProgress() == null ? 0 : p.getProgress());
            vo.setStatus(p.getStatus());
            vo.setStatusLabel(PrjConstants.statusLabel(p.getStatus()));

            boolean overdue = PrjConstants.overdue(p.getStatus(), p.getPlanEndDate(), today);
            vo.setOverdue(overdue);
            vo.setOverdueDays(PrjConstants.overdueDays(p.getStatus(), p.getPlanEndDate(), today));
            if (p.getActualEndDate() != null && p.getPlanEndDate() != null
                    && p.getActualEndDate().isAfter(p.getPlanEndDate())) {
                vo.setDelayDays((int) java.time.temporal.ChronoUnit.DAYS
                        .between(p.getPlanEndDate(), p.getActualEndDate()));
            }
            vo.setLastReportDate(p.getLastReportDate());
            vo.setDaysSinceReport(PrjConstants.daysSinceReport(p.getLastReportDate(), today));
            vo.setStale(PrjConstants.stale(p.getStatus(), p.getLastReportDate(), p.getStartDate(),
                    p.getCreatedAt() == null ? null : p.getCreatedAt().toLocalDate(), today));

            Set<String> present = catMap.getOrDefault(p.getId(), Set.of());
            List<String> missing = PrjConstants.REQUIRED_CATEGORIES.stream()
                    .filter(c -> !present.contains(c)).collect(Collectors.toList());
            vo.setDocCount(present.size());
            vo.setMissingCount(missing.size());
            vo.setMissingDocs(missing.stream().map(PrjConstants::docCategoryLabel).collect(Collectors.toList()));
            vo.setDocComplete(missing.isEmpty());
            vo.setReportCount(reportCounts.getOrDefault(p.getId(), 0L).intValue());

            vo.setRemark(p.getRemark());
            vo.setCreatedAt(p.getCreatedAt());
            vos.add(vo);
        }
        return vos;
    }

    private ProgressVo toProgressVo(PrjProgress r) {
        ProgressVo vo = new ProgressVo();
        vo.setId(r.getId());
        vo.setProjectId(r.getProjectId());
        vo.setReportDate(r.getReportDate());
        vo.setProgress(r.getProgress());
        vo.setNote(r.getNote());
        vo.setSubmittedBy(r.getSubmittedBy());
        vo.setRollbackFlag(r.getRollbackFlag());
        vo.setRollbackReason(r.getRollbackReason());
        vo.setCreatedAt(r.getCreatedAt() == null ? null : r.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        vo.setPhotos(splitPaths(r.getPhotoPaths()));
        return vo;
    }

    private DocVo toDocVo(PrjArchive d) {
        DocVo vo = new DocVo();
        vo.setId(d.getId());
        vo.setProjectId(d.getProjectId());
        vo.setCategory(d.getCategory());
        vo.setCategoryLabel(PrjConstants.docCategoryLabel(d.getCategory()));
        vo.setFileName(d.getFileName());
        vo.setFilePath(d.getFilePath());
        vo.setFileSize(d.getFileSize());
        vo.setRequiredFlag(d.getRequiredFlag());
        vo.setRemark(d.getRemark());
        vo.setCreatedAt(d.getCreatedAt());
        return vo;
    }

    /** 必备资料类别的 SQL IN 列表（值来自常量，不含外部输入） */
    private static String requiredCategorySql() {
        return PrjConstants.REQUIRED_CATEGORIES.stream()
                .map(c -> "'" + c + "'")
                .collect(Collectors.joining(","));
    }

    private static String joinPaths(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return null;
        }
        return paths.stream().filter(StringUtils::hasText).distinct()
                .collect(Collectors.joining(","));
    }

    private static List<String> splitPaths(String joined) {
        if (!StringUtils.hasText(joined)) {
            return new ArrayList<>();
        }
        return new ArrayList<>(new LinkedHashSet<>(List.of(joined.split(","))));
    }

    private static String nvl(String s) {
        return StringUtils.hasText(s) ? s : "/";
    }

    private static String safe(String s) {
        if (!StringUtils.hasText(s)) {
            return "未命名";
        }
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
