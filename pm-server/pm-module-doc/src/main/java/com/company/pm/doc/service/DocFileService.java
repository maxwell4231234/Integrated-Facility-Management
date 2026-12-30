package com.company.pm.doc.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.config.AppProperties;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.query.DocQuery;
import com.company.pm.doc.dto.request.DocFileMoveRequest;
import com.company.pm.doc.dto.request.DocSaveRequest;
import com.company.pm.doc.dto.request.PublishRequest;
import com.company.pm.doc.dto.vo.DocCategoryVo;
import com.company.pm.doc.dto.vo.DocDashStat;
import com.company.pm.doc.dto.vo.DocDashboardVo;
import com.company.pm.doc.dto.vo.DocFileVo;
import com.company.pm.doc.dto.vo.DocVersionVo;
import com.company.pm.doc.entity.DocFile;
import com.company.pm.doc.entity.DocFolder;
import com.company.pm.doc.entity.DocVersion;
import com.company.pm.doc.excel.DocExportRow;
import com.company.pm.doc.mapper.DocFileMapper;
import com.company.pm.doc.mapper.DocVersionMapper;
import com.company.pm.system.service.JobLogService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文件管理（原作业文件）：台账 CRUD、版本上传（version_no 递增）、发布（管理密码 + 归档 PDF）、
 * 作废、预览、导出、文件夹归属与批量移动；类别/文件夹由 DocCategoryService / DocFolderService 提供。
 * 只写 doc_ 表；归档、序号、附件存储全部走公共能力。
 */
@Service
public class DocFileService {

    private static final Logger log = LoggerFactory.getLogger(DocFileService.class);

    private final DocFileMapper fileMapper;
    private final DocVersionMapper versionMapper;
    private final DocFolderService folderService;
    private final DocCategoryService categoryService;
    private final SeqService seqService;
    private final ArchiveService archiveService;
    private final FileStorageService storageService;
    private final JobLogService jobLogService;
    private final AppProperties appProperties;
    /** 发布只把 DB 状态更新放事务里，PDF 转换/归档在提交后做，避免长事务锁表 */
    private final TransactionTemplate txTemplate;

    public DocFileService(DocFileMapper fileMapper, DocVersionMapper versionMapper,
                          DocFolderService folderService, DocCategoryService categoryService,
                          SeqService seqService, ArchiveService archiveService,
                          FileStorageService storageService, JobLogService jobLogService,
                          AppProperties appProperties, PlatformTransactionManager txManager) {
        this.fileMapper = fileMapper;
        this.versionMapper = versionMapper;
        this.folderService = folderService;
        this.categoryService = categoryService;
        this.seqService = seqService;
        this.archiveService = archiveService;
        this.storageService = storageService;
        this.jobLogService = jobLogService;
        this.appProperties = appProperties;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<DocFileVo> page(DocQuery q) {
        Page<DocFile> p = fileMapper.selectPage(q.toPage(), wrapper(q));
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 导出用：不分页，上限 2000 条（超出时 export 会在响应头给出总数与截断标记） */
    public List<DocFile> listAll(DocQuery q) {
        return fileMapper.selectPage(new Page<>(1, 2000, false), wrapper(q, true)).getRecords();
    }

    private LambdaQueryWrapper<DocFile> wrapper(DocQuery q) {
        return wrapper(q, true);
    }

    private LambdaQueryWrapper<DocFile> wrapper(DocQuery q, boolean ordered) {
        LambdaQueryWrapper<DocFile> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            // % _ \ 按字面匹配；匹配 编号 / 名称 / 当前原始文件名 / 适用岗位 / 编制人
            String kw = escapeLike(q.getKeyword().trim());
            w.and(x -> x.like(DocFile::getFileNo, kw)
                    .or().like(DocFile::getName, kw)
                    .or().like(DocFile::getVerName, kw)
                    .or().like(DocFile::getApplyPost, kw)
                    .or().like(DocFile::getAuthor, kw));
        }
        if (q.getFolderId() != null) {
            long fid = q.getFolderId();
            if (fid <= 0) {
                // 根目录（未分类）：兼容老数据 folder_id 为空的行
                w.and(x -> x.eq(DocFile::getFolderId, 0L).or().isNull(DocFile::getFolderId));
            } else if (Boolean.FALSE.equals(q.getIncludeSub())) {
                w.eq(DocFile::getFolderId, fid);
            } else {
                Set<Long> ids = folderService.subtreeIds(fid);
                w.in(DocFile::getFolderId, ids);
            }
        }
        w.eq(StringUtils.hasText(q.getCategory()), DocFile::getCategory, q.getCategory());
        if (StringUtils.hasText(q.getStatus())) {
            w.eq(DocFile::getStatus, q.getStatus());
        } else {
            // 默认不展示作废文件；要查历史必须显式选「已作废」
            w.ne(DocFile::getStatus, DocConstants.ST_OBSOLETE);
        }
        w.like(StringUtils.hasText(q.getApplyPost()), DocFile::getApplyPost, q.getApplyPost());
        if (Boolean.TRUE.equals(q.getMissingFile())) {
            w.and(x -> x.isNull(DocFile::getVersionNo).or().eq(DocFile::getVersionNo, 0));
        }
        w.ge(q.getEffectiveFrom() != null, DocFile::getEffectiveDate, q.getEffectiveFrom());
        w.le(q.getEffectiveTo() != null, DocFile::getEffectiveDate, q.getEffectiveTo());

        if (ordered) {
            // 已发布在前 → 待发布其次 → 作废最后；同状态按生效日期新→旧，NULL 排最后（ASC 会把 NULL 排最前）
            w.last("ORDER BY CASE status WHEN 'ACTIVE' THEN 0 WHEN 'DRAFT' THEN 1 ELSE 2 END, "
                    + "CASE WHEN effective_date IS NULL THEN 1 ELSE 0 END, effective_date DESC, id DESC");
        }
        return w;
    }

    public DocFile getEntity(Long id) {
        DocFile f = fileMapper.selectById(id);
        if (f == null) {
            throw BizException.notFound("文件不存在或已删除");
        }
        return f;
    }

    public DocFileVo get(Long id) {
        return toVos(List.of(getEntity(id))).get(0);
    }

    /** 编号：ZY-2026-001，按年递增、不跨日重置 */
    public String nextFileNo() {
        int year = LocalDate.now().getYear();
        long seq = seqService.next("doc_file_no:" + year, LocalDate.of(year, 1, 1));
        return String.format("ZY-%d-%03d", year, seq);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(DocSaveRequest req) {
        String no = StringUtils.hasText(req.getFileNo()) ? req.getFileNo().trim() : nextFileNo();
        checkNoUnique(no, null);
        categoryService.requireUsable(req.getCategory());
        DocFile f = new DocFile();
        f.setFolderId(DocConstants.ROOT_FOLDER);
        apply(f, req);
        f.setFileNo(no);
        f.setVersionNo(0);
        f.setStatus(DocConstants.ST_DRAFT);
        fileMapper.insert(f);
        AuditContext.setTargetId(f.getId());
        AuditContext.setAfter(auditSnapshot(f));
        return f.getId();
    }

    @Transactional
    public void update(Long id, DocSaveRequest req) {
        DocFile f = getEntity(id);
        if (DocConstants.ST_OBSOLETE.equals(f.getStatus())) {
            throw BizException.conflict("文件已作废，不能编辑");
        }
        if (DocConstants.ST_ACTIVE.equals(f.getStatus())) {
            throw BizException.conflict("已发布文件不能直接修改台账信息，请上传新版本修改");
        }
        String no = StringUtils.hasText(req.getFileNo()) ? req.getFileNo().trim() : f.getFileNo();
        checkNoUnique(no, id);
        categoryService.requireUsable(req.getCategory());
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(f)).get(0), 4000));
        AuditContext.setTargetId(id);
        apply(f, req);
        f.setFileNo(no);
        RowGuard.updated(fileMapper.updateById(f), "文件已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(f));
    }

    /** 删整份文件：物理清理版本行（唯一键 (file_id, version_no) 逻辑删除会占位），磁盘文件交给 FileGcService 回收 */
    @Transactional
    public void delete(Long id) {
        DocFile f = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(f)).get(0), 4000));
        AuditContext.setTargetId(id);
        // 只删台账（版本行物理删释放唯一键）；文件按 MD5 内容寻址，同内容可能被其他版本共用
        versionMapper.deleteByFile(id);
        fileMapper.deleteById(id);
    }

    /** 批量移动文件到目标文件夹（folderId 0 = 根目录）：只改 folder_id，磁盘路径不变 */
    @Transactional
    public Map<String, Object> move(DocFileMoveRequest req) {
        List<Long> ids = req.getIds() == null ? List.of() : req.getIds().stream()
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            throw BizException.param("请选择要移动的文件");
        }
        if (ids.size() > 200) {
            throw BizException.param("一次最多移动 200 个文件");
        }
        long target = folderService.requireFolder(req.getFolderId());
        List<DocFile> files = fileMapper.selectBatchIds(ids);
        if (files.size() != ids.size()) {
            throw BizException.notFound("部分文件不存在或已删除，请刷新后重试");
        }
        for (DocFile f : files) {
            long cur = f.getFolderId() == null ? DocConstants.ROOT_FOLDER : f.getFolderId();
            if (cur == target) {
                continue;
            }
            f.setFolderId(target);
            RowGuard.updated(fileMapper.updateById(f), "文件已被他人修改，请刷新后重试");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("ids", ids);
        after.put("folderId", target);
        AuditContext.setAfter(JsonUtils.toJsonQuietly(after, 2000));

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("moved", files.size());
        ret.put("folderId", target);
        return ret;
    }

    // ---------------------------------------------------------------- 版本

    public List<DocVersionVo> versions(Long fileId) {
        DocFile f = getEntity(fileId);
        int current = f.getVersionNo() == null ? 0 : f.getVersionNo();
        return versionsOf(fileId).stream().map(v -> toVersionVo(v, current)).collect(Collectors.toList());
    }

    public DocVersion getVersion(Long fileId, Long versionId) {
        getEntity(fileId);
        DocVersion v = versionMapper.selectById(versionId);
        if (v == null || !Objects.equals(v.getFileId(), fileId)) {
            throw BizException.notFound("版本不存在或不属于该文件");
        }
        return v;
    }

    /**
     * 上传新版本：version_no = 当前最大版本 + 1；回写台账的当前版本字段。
     * 已发布的文件上传新版会退回「待发布」——内容变了就必须重新走发布（含管理密码与归档）。
     */
    @Transactional
    public DocVersionVo uploadVersion(Long fileId, MultipartFile file, String changeNote) {
        DocFile f = getEntity(fileId);
        if (DocConstants.ST_OBSOLETE.equals(f.getStatus())) {
            throw BizException.conflict("文件已作废，不能继续上传版本；如需恢复使用请新建台账");
        }
        checkUploadSize(file);
        AuditContext.setBefore("{\"versionNo\":" + (f.getVersionNo() == null ? 0 : f.getVersionNo()) + "}");
        AuditContext.setTargetId(fileId);

        Integer max = versionMapper.maxVersionNo(fileId);
        int next = (max == null ? 0 : max) + 1;
        StoredFile stored = storageService.store(file, DocConstants.MODULE, "version");

        DocVersion v = new DocVersion();
        v.setFileId(fileId);
        v.setVersionNo(next);
        v.setFileName(stored.getOriginalName());
        v.setFilePath(stored.getRelPath());
        v.setFileSize(stored.getSize());
        v.setMd5(stored.getMd5());
        v.setChangeNote(StringUtils.hasText(changeNote) ? changeNote.trim() : null);
        v.setUploadedBy(com.company.pm.common.security.UserContext.realName());
        v.setUploadedAt(LocalDateTime.now());

        // 先按乐观锁回写台账：并发两次上传只有先提交的一方能过，
        // 另一方 updateById 返回 0 行 → 1009，不会出现两个同号版本
        f.setVersionNo(next);
        f.setVerPath(stored.getRelPath());
        f.setVerName(stored.getOriginalName());
        f.setVerSize(stored.getSize());
        f.setStatus(DocConstants.ST_DRAFT);
        RowGuard.updated(fileMapper.updateById(f), "文件已被他人修改，请刷新后重试");
        try {
            versionMapper.insert(v);
        } catch (DuplicateKeyException e) {
            // 唯一键 (file_id, version_no) 兜底：撞键同样按并发冲突返回 1009
            throw BizException.conflict("版本号已被他人占用，请刷新后重试");
        }
        Map<String, Object> after = auditMap(f);
        after.put("versionNo", next);
        after.put("versionFileName", stored.getOriginalName());
        after.put("versionFileSize", stored.getSize());
        AuditContext.setAfter(JsonUtils.toJsonQuietly(after, 4000));

        log.info("文件 {} 上传版本 V{}：{}", f.getFileNo(), next, stored.getOriginalName());
        return toVersionVo(v, next);
    }

    // ---------------------------------------------------------------- 发布 / 作废

    /**
     * 发布：需管理密码（接口注解）。写 publish_date / effective_date，状态置 ACTIVE，
     * 并把当前版本转成 PDF 归档，命名 文件管理_<编号>_<名称>_V<版本>_yyyyMMdd_NN.pdf。
     */
    public Map<String, Object> publish(Long id, PublishRequest req) {
        DocFile f = getEntity(id);
        if (DocConstants.ST_OBSOLETE.equals(f.getStatus())) {
            throw BizException.conflict("文件已作废，不能发布");
        }
        int versionNo = f.getVersionNo() == null ? 0 : f.getVersionNo();
        if (versionNo <= 0 || !StringUtils.hasText(f.getVerPath())) {
            throw BizException.param("请先上传文件版本再发布");
        }
        DocVersion current = currentVersion(id);
        if (current == null) {
            throw BizException.conflict("台账记录的当前版本不存在，请重新上传");
        }

        LocalDate publishDate = req == null || req.getPublishDate() == null ? LocalDate.now() : req.getPublishDate();
        LocalDate effectiveDate = req == null || req.getEffectiveDate() == null ? publishDate : req.getEffectiveDate();
        if (effectiveDate.isBefore(publishDate)) {
            throw BizException.param("生效日期不能早于发布日期");
        }

        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(f)).get(0), 4000));
        AuditContext.setTargetId(id);

        f.setStatus(DocConstants.ST_ACTIVE);
        f.setPublishDate(publishDate);
        f.setEffectiveDate(effectiveDate);
        // 事务里只做状态更新（乐观锁），提交后再做 LibreOffice 转换与归档文件写入
        txTemplate.executeWithoutResult(status ->
                RowGuard.updated(fileMapper.updateById(f), "文件已被他人修改，请刷新后重试"));
        AuditContext.setAfter(auditSnapshot(f));

        String archivedName = archiveQuietly(f, current);

        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("id", id);
        ret.put("status", f.getStatus());
        ret.put("statusLabel", DocConstants.statusLabel(f.getStatus()));
        ret.put("versionNo", versionNo);
        ret.put("versionLabel", "V" + versionNo);
        ret.put("publishDate", publishDate);
        ret.put("effectiveDate", effectiveDate);
        ret.put("archived", archivedName);
        ret.put("message", "已发布 V" + versionNo + (archivedName == null ? "（归档失败，请查看日志）" : "，并生成归档 PDF"));
        return ret;
    }

    /** 作废：不删数据，只改状态；默认列表不再展示，按状态筛选仍可查历史 */
    @Transactional
    public void obsolete(Long id, String reason) {
        DocFile f = getEntity(id);
        if (DocConstants.ST_OBSOLETE.equals(f.getStatus())) {
            throw BizException.conflict("文件已经是作废状态");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(f)).get(0), 4000));
        AuditContext.setTargetId(id);
        String note = StringUtils.hasText(reason) ? reason.trim() : "未填写";
        String remark = StringUtils.hasText(f.getRemark())
                ? f.getRemark() + "；作废原因：" + note
                : "作废原因：" + note;
        if (remark.length() > 500) {
            remark = remark.substring(remark.length() - 500);
        }
        f.setStatus(DocConstants.ST_OBSOLETE);
        f.setRemark(remark);
        RowGuard.updated(fileMapper.updateById(f), "文件已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(f));
        log.info("文件 {} 作废：{}", f.getFileNo(), note);
    }

    // ---------------------------------------------------------------- 概览 / 导出 / 匹配

    /** 单个上传文件大小显式校验（配置 app.upload-max-mb），超限返回 1001 而非等到容器抛异常 */
    private void checkUploadSize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.param("上传文件为空");
        }
        int maxMb = appProperties == null ? 50 : appProperties.getUploadMaxMb();
        long maxBytes = maxMb * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw BizException.param("文件大小不能超过 " + maxMb + " MB（当前 "
                    + Math.round(file.getSize() / 1024.0 / 1024.0 * 10) / 10.0 + " MB）");
        }
    }

    /**
     * 概览（S6-05）：SQL 聚合（概要 1 + 分类 1），不加载全表。
     * 口径：total 含全部状态（含已作废）；missingFile 只算未作废且一版都没上传的文件，
     * 与默认列表（不传 status 时排除 OBSOLETE）+ missingFile=true 的 total 一致；
     * byCategory 含全部状态，各项之和 = total。
     */
    public DocDashboardVo dashboard() {
        LocalDate today = LocalDate.now();
        DocDashStat s = fileMapper.selectDashStat(today.minusDays(30));
        if (s == null) {
            s = new DocDashStat();
        }
        DocDashboardVo vo = new DocDashboardVo();
        vo.setTotal(nvl(s.getTotal()));
        vo.setActive(nvl(s.getActive()));
        vo.setDraft(nvl(s.getDraft()));
        vo.setObsolete(nvl(s.getObsolete()));
        vo.setMissingFile(nvl(s.getMissingFile()));
        vo.setRecentPublished(nvl(s.getRecentPublished()));

        Map<String, DocDashboardVo.CategoryStat> catMap = new LinkedHashMap<>();
        for (DocCategoryVo c : categoryService.list(true)) {
            catMap.put(c.getCode(), new DocDashboardVo.CategoryStat(c.getCode(), c.getName(), 0));
        }
        for (DocDashboardVo.CategoryStat cs : fileMapper.selectCategoryCounts()) {
            DocDashboardVo.CategoryStat target = catMap.get(cs.getCode());
            if (target != null) {
                target.setCount(cs.getCount());
            } else {
                // 类别已被删除但历史文件仍引用：保留统计，保证 byCategory 之和 = total
                catMap.put(cs.getCode(), new DocDashboardVo.CategoryStat(cs.getCode(), cs.getCode(), cs.getCount()));
            }
        }
        vo.setByCategory(new ArrayList<>(catMap.values()));
        return vo;
    }

    public void export(DocQuery q, HttpServletResponse response) {
        long total = fileMapper.selectCount(wrapper(q, false));
        List<DocExportRow> rows = buildRows(listAll(q));
        if (total > rows.size()) {
            // 导出上限 2000 条：超出时通过响应头告知总数，前端 download() 统一提示缩小筛选范围
            response.setHeader("X-Export-Truncated", "true");
            response.setHeader("X-Export-Total", String.valueOf(total));
            response.setHeader("Access-Control-Expose-Headers",
                    "Content-Disposition, X-Export-Truncated, X-Export-Total");
        }
        ExcelHelper.write(response, "文件管理台账", "文件管理台账", DocExportRow.class, rows);
    }

    public List<DocExportRow> buildRows(List<DocFile> list) {
        Map<String, String> labels = categoryService.labelMap();
        Map<Long, DocFolder> folders = folderService.folderMap();
        List<DocExportRow> rows = new ArrayList<>();
        int no = 0;
        for (DocFile f : list) {
            DocExportRow r = new DocExportRow();
            r.setNo(++no);
            r.setFileNo(f.getFileNo());
            r.setName(f.getName());
            r.setCategory(categoryService.labelOf(f.getCategory(), labels));
            r.setFolderPath(folderPathOf(f, folders));
            r.setApplyPost(nvl(f.getApplyPost()));
            r.setVersionLabel(versionLabel(f.getVersionNo()));
            r.setStatus(DocConstants.statusLabel(f.getStatus()));
            r.setPublishDate(f.getPublishDate() == null ? "" : f.getPublishDate().toString());
            r.setEffectiveDate(f.getEffectiveDate() == null ? "" : f.getEffectiveDate().toString());
            r.setAuthor(nvl(f.getAuthor()));
            r.setReviewer(nvl(f.getReviewer()));
            r.setCurrentName(nvl(f.getVerName()));
            r.setRemark(nvl(f.getRemark()));
            rows.add(r);
        }
        return rows;
    }

    /** 与维保作业匹配（预留）：按类别 + 岗位取已发布文件，供维保侧「作业时看指导书」调用 */
    public List<DocFileVo> match(String category, String post, Integer limit) {
        int size = limit == null || limit <= 0 ? 10 : Math.min(limit, 50);
        String p = StringUtils.hasText(post) ? post.trim() : null;
        // 岗位按「、」拆分后精确匹配（SQL 里用 LOCATE('、post、', '、apply_post、')），
        // 返回内容由 toVos 补齐 currentName / currentSize（即 verName / verSize）等字段
        List<DocFile> list = fileMapper.selectMatch(
                StringUtils.hasText(category) ? category.trim() : null,
                p,
                size);
        return toVos(list);
    }

    // ---------------------------------------------------------------- 内部

    private List<DocVersion> versionsOf(Long fileId) {
        return versionMapper.selectList(new LambdaQueryWrapper<DocVersion>()
                .eq(DocVersion::getFileId, fileId)
                .orderByDesc(DocVersion::getVersionNo));
    }

    private DocVersion currentVersion(Long fileId) {
        DocFile f = getEntity(fileId);
        int no = f.getVersionNo() == null ? 0 : f.getVersionNo();
        if (no <= 0) {
            return null;
        }
        return versionMapper.selectOne(new LambdaQueryWrapper<DocVersion>()
                .eq(DocVersion::getFileId, fileId)
                .eq(DocVersion::getVersionNo, no)
                .last("LIMIT 1"));
    }

    /**
     * 发布归档：当前版本是 PDF 直接归档；Office 先转 PDF（转失败退回原文件）；其余按原扩展名归档。
     * 归档失败不阻断发布，返回 null 由前端提示。
     */
    private String archiveQuietly(DocFile f, DocVersion v) {
        try {
            Path src = storageService.resolve(v.getFilePath());
            if (!Files.exists(src)) {
                log.warn("文件 {} 的版本文件不存在，跳过归档：{}", f.getFileNo(), v.getFilePath());
                return null;
            }
            String ext = DocConstants.extOf(v.getFileName());
            Path contentPath = src;
            if (DocConstants.isOffice(ext)) {
                Path pdf = storageService.previewPdf(v.getFilePath(), v.getMd5());
                if (pdf != null) {
                    contentPath = pdf;
                    ext = "pdf";
                }
            }
            byte[] content = Files.readAllBytes(contentPath);
            String baseName = f.getFileNo() + "_" + f.getName() + "_V" + v.getVersionNo();
            var result = archiveService.archive(new ArchiveCommand()
                    .setModuleCode(DocConstants.MODULE)
                    .setObjectType("doc_file")
                    .setObjectId(f.getId())
                    .setVersionNo(v.getVersionNo())
                    .setFileName(baseName)
                    .setExt(ext)
                    .setContent(content)
                    .setTriggerType("publish"));
            return result.getFileName();
        } catch (IOException | RuntimeException e) {
            log.warn("文件 {} 发布归档失败：{}", f.getFileNo(), e.getMessage());
            recordArchiveFailure(f, v, e);
            return null;
        }
    }

    private void recordArchiveFailure(DocFile f, DocVersion v, Exception e) {
        try {
            jobLogService.recordFailure("doc-archive", "publish",
                    "module=doc objectType=doc_file objectId=" + f.getId()
                            + " versionNo=" + v.getVersionNo() + " error=" + e.getMessage());
        } catch (Exception logErr) {
            log.warn("写归档失败任务日志失败：{}", logErr.getMessage());
        }
    }

    private Map<String, Object> auditMap(DocFile f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.getId());
        m.put("fileNo", f.getFileNo());
        m.put("name", f.getName());
        m.put("category", f.getCategory());
        m.put("status", f.getStatus());
        m.put("versionNo", f.getVersionNo());
        m.put("verName", f.getVerName());
        m.put("publishDate", f.getPublishDate() == null ? null : f.getPublishDate().toString());
        m.put("effectiveDate", f.getEffectiveDate() == null ? null : f.getEffectiveDate().toString());
        return m;
    }

    private String auditSnapshot(DocFile f) {
        return JsonUtils.toJsonQuietly(auditMap(f), 4000);
    }

    private void apply(DocFile f, DocSaveRequest req) {
        f.setName(req.getName().trim());
        f.setCategory(req.getCategory().trim());
        if (req.getFolderId() != null) {
            f.setFolderId(folderService.requireFolder(req.getFolderId()));
        }
        f.setApplyPost(trimToNull(req.getApplyPost()));
        f.setAuthor(trimToNull(req.getAuthor()));
        f.setReviewer(trimToNull(req.getReviewer()));
        f.setRemark(trimToNull(req.getRemark()));
    }

    private void checkNoUnique(String no, Long excludeId) {
        long occupied = fileMapper.countByNo(no, excludeId == null ? -1L : excludeId);
        if (occupied > 0) {
            throw BizException.conflict("文件编号已被占用：" + no + "（含已删除记录，编号不可复用）");
        }
    }

    private List<DocFileVo> toVos(List<DocFile> list) {
        List<DocFileVo> vos = new ArrayList<>();
        if (list.isEmpty()) {
            return vos;
        }
        List<Long> ids = list.stream().map(DocFile::getId).collect(Collectors.toList());
        Map<Long, Integer> counts = new HashMap<>();
        for (DocVersion v : versionMapper.selectList(new LambdaQueryWrapper<DocVersion>()
                .in(DocVersion::getFileId, ids))) {
            counts.merge(v.getFileId(), 1, Integer::sum);
        }
        Map<String, String> labels = categoryService.labelMap();
        Map<Long, DocFolder> folders = folderService.folderMap();
        for (DocFile f : list) {
            DocFileVo vo = new DocFileVo();
            vo.setId(f.getId());
            vo.setFileNo(f.getFileNo());
            vo.setName(f.getName());
            vo.setCategory(f.getCategory());
            vo.setCategoryLabel(categoryService.labelOf(f.getCategory(), labels));
            long folderId = f.getFolderId() == null ? DocConstants.ROOT_FOLDER : f.getFolderId();
            vo.setFolderId(folderId);
            if (folderId > 0) {
                DocFolder folder = folders.get(folderId);
                if (folder != null) {
                    vo.setFolderName(folder.getName());
                    vo.setFolderPath(folderService.pathLabel(folder, folders));
                }
            }
            vo.setApplyPost(f.getApplyPost());
            vo.setVersionNo(f.getVersionNo() == null ? 0 : f.getVersionNo());
            vo.setVersionLabel(versionLabel(f.getVersionNo()));
            vo.setPublishDate(f.getPublishDate());
            vo.setEffectiveDate(f.getEffectiveDate());
            vo.setAuthor(f.getAuthor());
            vo.setReviewer(f.getReviewer());
            vo.setStatus(f.getStatus() == null ? DocConstants.ST_DRAFT : f.getStatus());
            vo.setStatusLabel(DocConstants.statusLabel(vo.getStatus()));
            vo.setCurrentName(f.getVerName());
            vo.setCurrentSize(f.getVerSize());
            vo.setRemark(f.getRemark());
            vo.setHasFile(f.getVersionNo() != null && f.getVersionNo() > 0);
            vo.setUpdatedAt(f.getUpdatedAt());
            vo.setVersionCount(counts.getOrDefault(f.getId(), 0));
            vos.add(vo);
        }
        return vos;
    }

    private DocVersionVo toVersionVo(DocVersion v, int currentNo) {
        DocVersionVo vo = new DocVersionVo();
        vo.setId(v.getId());
        vo.setFileId(v.getFileId());
        vo.setVersionNo(v.getVersionNo());
        vo.setVersionLabel("V" + v.getVersionNo());
        vo.setFileName(v.getFileName());
        vo.setFileSize(v.getFileSize());
        vo.setChangeNote(v.getChangeNote());
        vo.setUploadedBy(v.getUploadedBy());
        vo.setUploadedAt(v.getUploadedAt());
        vo.setCurrent(v.getVersionNo() != null && v.getVersionNo() == currentNo);
        String ext = DocConstants.extOf(v.getFileName());
        vo.setPreviewable("pdf".equals(ext) || DocConstants.isImage(ext) || DocConstants.isOffice(ext));
        return vo;
    }

    /** LIKE 通配符按字面匹配（MySQL / H2 默认转义符为反斜杠） */
    private static String escapeLike(String kw) {
        return kw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 文件所在文件夹全路径（根目录返回空串） */
    private String folderPathOf(DocFile f, Map<Long, DocFolder> folders) {
        long fid = f.getFolderId() == null ? DocConstants.ROOT_FOLDER : f.getFolderId();
        if (fid <= 0) {
            return "";
        }
        DocFolder folder = folders.get(fid);
        return folder == null ? "" : folderService.pathLabel(folder, folders);
    }

    private static String versionLabel(Integer no) {
        return no == null || no <= 0 ? "未上传" : "V" + no;
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static long nvl(Long v) {
        return v == null ? 0L : v;
    }

    /** 供 Controller 校验「当前版本」用，避免 Controller 里再查一次库 */
    public DocVersion requireCurrentVersion(Long fileId) {
        DocVersion v = currentVersion(fileId);
        if (v == null) {
            throw BizException.param("尚未上传文件版本");
        }
        return v;
    }
}
