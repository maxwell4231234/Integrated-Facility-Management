package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.UploadPolicy;
import com.company.pm.maintenance.dto.ReportItem;
import com.company.pm.maintenance.dto.vo.BundleFileVo;
import com.company.pm.maintenance.dto.vo.ReportPhotoVo;
import com.company.pm.maintenance.entity.MntReport;
import com.company.pm.maintenance.entity.MntReportPhoto;
import com.company.pm.maintenance.mapper.MntReportMapper;
import com.company.pm.maintenance.mapper.MntReportPhotoMapper;
import com.company.pm.maintenance.support.ReportHtmlBuilder;
import com.company.pm.maintenance.support.ReportItemConverter;
import com.company.pm.maintenance.support.ReportPdfRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 维保报告包：一份报告一个目录，照片、项目 json、导出 pdf 全部放在里面。
 *
 * <p>目录规则（相对 attachment-root）：
 * <pre>
 * maintenance/report/{yyyy}/{MM}/{R{id}[_{设备编号}]}/
 *   ├── report.json              项目文件（「存项目」）
 *   ├── report.pdf               导出的 PDF
 *   ├── photo-01-01.jpg          第 1 页第 1 格
 *   └── photo-01-02.jpg
 * </pre>
 *
 * <p>为什么不用 {@link FileStorageService} 的通用路径（module/bizType/yyyyMM/md5分片/uuid）：
 * 通用路径是「内容寻址」，一个文件一个位置，适合散落的附件；报告包是「一实体一目录」，
 * 要求同一份报告的所有产物能整包拷走、整包归档、整包删除。两种语义不一样，各走各的。
 * 但安全校验（路径穿越）仍然复用 {@code storage.resolve()}。
 *
 * <p>年月取报告的 {@code report_year / report_month}（业务年月），不是上传时间 ——
 * 12 月补填 3 月的报告，应该落在 3 月的目录里。
 */
@Service
public class ReportBundleService {

    private static final Logger log = LoggerFactory.getLogger(ReportBundleService.class);

    /** 与 UploadPolicy 的键保持一致 */
    private static final String MODULE = "maintenance";
    private static final String BIZ = "report";

    public static final String JSON_NAME = "report.json";
    public static final String PDF_NAME = "report.pdf";

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final MntReportMapper reportMapper;
    private final MntReportPhotoMapper photoMapper;
    private final FileStorageService storage;

    public ReportBundleService(MntReportMapper reportMapper, MntReportPhotoMapper photoMapper,
                               FileStorageService storage) {
        this.reportMapper = reportMapper;
        this.photoMapper = photoMapper;
        this.storage = storage;
    }

    // ---------------------------------------------------------------- 目录

    /**
     * 取（必要时创建）报告包目录，并把相对路径回写到 mnt_report.bundle_path。
     * 目录名一旦落定就不再变 —— 设备编号改了也不搬，避免文件散架。
     */
    public Path ensureDir(MntReport r) {
        String rel = r.getBundlePath();
        if (rel == null || rel.isBlank()) {
            rel = buildRelPath(r);
            // 用 LambdaUpdateWrapper 直接改，绕开乐观锁：并发建目录时谁后写谁赢，值是一样的
            reportMapper.update(null, new LambdaUpdateWrapper<MntReport>()
                    .eq(MntReport::getId, r.getId())
                    .set(MntReport::getBundlePath, rel));
            r.setBundlePath(rel);
        }
        Path dir = storage.resolve(rel);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new BizException("报告目录创建失败：" + e.getMessage());
        }
        return dir;
    }

    /** 只解析不创建，用于读取；目录不存在返回 null */
    public Path dirIfExists(MntReport r) {
        if (r.getBundlePath() == null || r.getBundlePath().isBlank()) {
            return null;
        }
        Path dir = storage.resolve(r.getBundlePath());
        return Files.isDirectory(dir) ? dir : null;
    }

    /**
     * 报告的业务年月变了，把整个报告包从旧 {@code {yyyy}/{MM}/} 搬到新目录。
     *
     * <p>只替换年月前缀，目录名（{@code R{id}_{设备编号}}）原样保留 —— 设备编号改动
     * 不触发搬迁，避免「改个编号就搬一次文件」。
     *
     * <p>顺序是「先搬文件、再改 DB」。若随后的 {@code updateById} 因乐观锁冲突回滚，
     * 文件已在新位置、DB 仍指旧位置；下次保存时本方法会走「旧目录不存在 → 只改 DB」
     * 分支自愈，不会丢文件。
     *
     * @return 是否真的搬迁了（没有报告包目录、或年月未变时返回 false）
     */
    public boolean relocateForYearMonth(MntReport r, Integer year, Integer month) {
        String cur = r.getBundlePath();
        if (cur == null || cur.isBlank() || year == null || month == null) {
            return false;
        }
        String dirName = cur.substring(cur.lastIndexOf('/') + 1);
        String target = MODULE + "/" + BIZ + "/" + year + "/" + String.format("%02d", month) + "/" + dirName;
        if (target.equals(cur)) {
            return false;
        }

        Path oldDir = storage.resolve(cur);
        Path newDir = storage.resolve(target);
        if (Files.isDirectory(oldDir)) {
            try {
                Files.createDirectories(newDir);
                try (var it = Files.list(oldDir)) {
                    for (Path p : it.toList()) {
                        Files.move(p, newDir.resolve(p.getFileName().toString()),
                                StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                Files.deleteIfExists(oldDir);
                pruneEmptyParents(oldDir);
            } catch (IOException e) {
                throw new BizException("报告包迁移失败（" + cur + " → " + target + "）：" + e.getMessage());
            }
        }

        // 绕开乐观锁直接改路径：这是「文件已经在哪」的事实同步，不该被业务版本号拦住
        reportMapper.update(null, new LambdaUpdateWrapper<MntReport>()
                .eq(MntReport::getId, r.getId())
                .set(MntReport::getBundlePath, target));
        r.setBundlePath(target);

        String oldPrefix = cur + "/";
        String newPrefix = target + "/";
        List<MntReportPhoto> photos = photoMapper.selectList(new LambdaQueryWrapper<MntReportPhoto>()
                .eq(MntReportPhoto::getReportId, r.getId()));
        for (MntReportPhoto p : photos) {
            String fp = p.getFilePath();
            if (fp != null && fp.startsWith(oldPrefix)) {
                p.setFilePath(newPrefix + fp.substring(oldPrefix.length()));
                photoMapper.updateById(p);
            }
        }
        log.info("报告包已按年月迁移 report={} {} → {}", r.getId(), cur, target);
        return true;
    }

    private String buildRelPath(MntReport r) {
        int year = r.getReportYear() == null ? LocalDateTime.now().getYear() : r.getReportYear();
        int month = r.getReportMonth() == null ? LocalDateTime.now().getMonthValue() : r.getReportMonth();
        return MODULE + "/" + BIZ + "/" + year + "/" + String.format("%02d", month)
                + "/" + dirName(r);
    }

    /** R{id}，有设备编号时带上，方便运维在服务器上认人 */
    private String dirName(MntReport r) {
        String base = "R" + r.getId();
        String devNo = safe(r.getDevNo(), 40);
        return devNo.isEmpty() ? base : base + "_" + devNo;
    }

    /**
     * 搬走一份报告后，顺手清掉因此变空的 {yyyy}/{MM} 目录。
     * 只往上走到 maintenance/report 为止，非空立即停手（同月还有其他报告时不能删）。
     */
    private void pruneEmptyParents(Path dir) {
        Path root = storage.resolve(MODULE + "/" + BIZ);
        Path p = dir.getParent();
        while (p != null && !p.equals(root) && p.startsWith(root)) {
            try {
                Files.deleteIfExists(p);
            } catch (java.nio.file.DirectoryNotEmptyException e) {
                return;
            } catch (IOException e) {
                return;
            }
            p = p.getParent();
        }
    }

    // ---------------------------------------------------------------- 照片

    public List<ReportPhotoVo> listPhotos(Long reportId) {
        MntReport r = requireReport(reportId);
        List<MntReportPhoto> rows = photoMapper.selectList(new LambdaQueryWrapper<MntReportPhoto>()
                .eq(MntReportPhoto::getReportId, reportId)
                .orderByAsc(MntReportPhoto::getPageNo)
                .orderByAsc(MntReportPhoto::getSlotNo));
        List<ReportPhotoVo> out = new ArrayList<>(rows.size());
        for (MntReportPhoto p : rows) {
            out.add(toVo(r.getId(), p));
        }
        return out;
    }

    /** 上传/替换一格照片：同一格重传就覆盖，扩展名变了顺手清掉旧文件 */
    public ReportPhotoVo savePhoto(Long reportId, int pageNo, int slotNo, MultipartFile file) {
        if (pageNo < 0 || slotNo < 0) {
            throw BizException.param("照片页序号不合法");
        }
        MntReport r = requireReport(reportId);
        if (file == null || file.isEmpty()) {
            throw BizException.param("上传文件为空");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException("读取上传文件失败：" + e.getMessage());
        }
        String name = file.getOriginalFilename() == null ? "photo" : file.getOriginalFilename();
        UploadPolicy.check(MODULE, BIZ, name, bytes);
        String ext = FileStorageService.extOf(name);
        if (ext.isEmpty()) {
            throw BizException.param("照片缺少扩展名");
        }

        Path dir = ensureDir(r);
        String fileName = String.format("photo-%02d-%02d.%s", pageNo + 1, slotNo + 1, ext);
        Path target = dir.resolve(fileName);
        try {
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new BizException("照片写入失败：" + e.getMessage());
        }
        String relPath = r.getBundlePath() + "/" + fileName;

        MntReportPhoto old = photoMapper.selectOne(new LambdaQueryWrapper<MntReportPhoto>()
                .eq(MntReportPhoto::getReportId, reportId)
                .eq(MntReportPhoto::getPageNo, pageNo)
                .eq(MntReportPhoto::getSlotNo, slotNo));

        MntReportPhoto row = old == null ? new MntReportPhoto() : old;
        if (old != null && old.getFilePath() != null && !old.getFilePath().equals(relPath)) {
            // 换了扩展名：旧文件在同一目录里，直接删，不用担心共用（槽位文件名唯一）
            try {
                Files.deleteIfExists(storage.resolve(old.getFilePath()));
            } catch (IOException ignored) {
                log.debug("清理旧照片失败 {}", old.getFilePath());
            }
        }
        row.setReportId(reportId);
        row.setPageNo(pageNo);
        row.setSlotNo(slotNo);
        row.setFileName(name);
        row.setFilePath(relPath);
        row.setFileSize((long) bytes.length);
        row.setMd5(DigestUtils.md5DigestAsHex(bytes));
        if (old == null) {
            photoMapper.insert(row);
        } else {
            photoMapper.updateById(row);
        }
        return toVo(reportId, row);
    }

    /** 删一格照片：删索引行 + 删物理文件（槽位文件独占，删了不会误伤） */
    public void deletePhoto(Long reportId, int pageNo, int slotNo) {
        requireReport(reportId);
        MntReportPhoto row = photoMapper.selectOne(new LambdaQueryWrapper<MntReportPhoto>()
                .eq(MntReportPhoto::getReportId, reportId)
                .eq(MntReportPhoto::getPageNo, pageNo)
                .eq(MntReportPhoto::getSlotNo, slotNo));
        if (row == null) {
            return;
        }
        photoMapper.deleteBySlot(reportId, pageNo, slotNo);
        if (row.getFilePath() != null) {
            try {
                Files.deleteIfExists(storage.resolve(row.getFilePath()));
            } catch (IOException ignored) {
                log.debug("删除照片文件失败 {}", row.getFilePath());
            }
        }
    }

    // ---------------------------------------------------------------- 项目 json / PDF

    /** 「保存」：把项目文件写到包目录，固定名 report.json，重复保存直接覆盖（更新替代） */
    public String saveJson(Long reportId, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw BizException.param("项目文件内容为空");
        }
        // 轻量校验：必须是 UTF-8 JSON 对象，避免把任意文件塞进包目录
        String head = new String(bytes, 0, Math.min(bytes.length, 64), java.nio.charset.StandardCharsets.UTF_8).trim();
        if (!head.startsWith("{")) {
            throw BizException.param("项目文件不是合法的 JSON");
        }
        return writeFixed(reportId, JSON_NAME, bytes);
    }

    /**
     * 生成报告 PDF 并归档：固定名 {@code report.pdf}，重复生成直接覆盖（更新替代）。
     *
     * <p>PDF <b>由后端渲染</b>，不再接收前端上传的字节。原因是前端渲染受浏览器版本、
     * 字体、缩放比例影响，同一个人的同一份报告在不同机器上导出的结果可能不一样；
     * 后端渲染只取决于数据本身，任何客户端、任何时间生成的结果都一致。
     *
     * <p>照片、检查项、版式全部从库里取，所以调用前必须先把报告和照片存好
     * （前端保存顺序：入库 → 照片 → json → 本方法）。
     */
    public String generatePdf(Long reportId) {
        MntReport r = requireReport(reportId);
        List<ReportItem> items = itemsForPrint(r);
        Map<String, ReportHtmlBuilder.Photo> photos = loadPhotosForPrint(reportId);

        String html = ReportHtmlBuilder.build(r, items, photos);
        byte[] pdf = ReportPdfRenderer.render(html);

        log.info("报告 {} PDF 生成完成：{} 字节，检查项 {} 条，照片 {} 张",
                reportId, pdf.length, items.size(), photos.size());
        return writeFixed(reportId, PDF_NAME, pdf);
    }

    /**
     * 取检查项：优先 items_json，解析不了退回文本视图。
     * 与 {@code MntReportService.itemsOf} 同一套降级思路 —— 报告永远要能出 PDF。
     */
    private List<ReportItem> itemsForPrint(MntReport r) {
        if (r.getItemsJson() != null && !r.getItemsJson().isBlank()) {
            try {
                List<ReportItem> items = ReportItemConverter.fromJson(r.getItemsJson());
                if (!items.isEmpty()) {
                    return items;
                }
            } catch (RuntimeException e) {
                log.warn("报告 {} 的 items_json 解析失败，PDF 退回文本视图：{}", r.getId(), e.getMessage());
            }
        }
        return ReportItemConverter.fromText(r.getItemsText(), r.getExtraItems());
    }

    /** 读报告包里的照片，key = 页序号-格序号（都从 0 起），与前端 photos 的键一致 */
    private Map<String, ReportHtmlBuilder.Photo> loadPhotosForPrint(Long reportId) {
        List<MntReportPhoto> rows = photoMapper.selectList(new LambdaQueryWrapper<MntReportPhoto>()
                .eq(MntReportPhoto::getReportId, reportId));
        Map<String, ReportHtmlBuilder.Photo> out = new HashMap<>(rows.size() * 2);
        for (MntReportPhoto p : rows) {
            String where = "第 " + (p.getPageNo() + 1) + " 页第 " + (p.getSlotNo() + 1) + " 格";
            try {
                Path file = storage.resolve(p.getFilePath());
                if (!Files.isRegularFile(file)) {
                    log.warn("报告 {} {} 照片文件不存在，PDF 中留空：{}", reportId, where, p.getFilePath());
                    continue;
                }
                ReportHtmlBuilder.Photo photo = toPrintPhoto(Files.readAllBytes(file), p);
                if (photo != null) {
                    out.put(p.getPageNo() + "-" + p.getSlotNo(), photo);
                }
            } catch (IOException | RuntimeException e) {
                log.warn("报告 {} {} 照片读取失败，PDF 中留空：{}", reportId, where, e.getMessage());
            }
        }
        return out;
    }

    /**
     * 转成可嵌入 PDF 的图片。PDF 只认 JPEG / PNG，所以 gif / bmp / webp 一律转 PNG。
     * 解不出来的（如缺少 WebP 解码器）返回 null，该格留空而不是让整份 PDF 失败。
     */
    private ReportHtmlBuilder.Photo toPrintPhoto(byte[] bytes, MntReportPhoto row) {
        int[] size = imageSize(bytes);
        if (size == null) {
            log.warn("照片格式无法解码，PDF 中留空：{}", row.getFilePath());
            return null;
        }
        String ext = extOf(row.getFilePath());
        if ("jpg".equals(ext) || "jpeg".equals(ext)) {
            return new ReportHtmlBuilder.Photo(bytes, "image/jpeg", size[0], size[1]);
        }
        if ("png".equals(ext)) {
            return new ReportHtmlBuilder.Photo(bytes, "image/png", size[0], size[1]);
        }
        byte[] png = toPng(bytes);
        return png == null ? null : new ReportHtmlBuilder.Photo(png, "image/png", size[0], size[1]);
    }

    /** 只读图片头拿宽高，不解码整张图（一页六张原图，全解码很吃内存） */
    private static int[] imageSize(byte[] bytes) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> it = ImageIO.getImageReaders(iis);
            if (!it.hasNext()) {
                return null;
            }
            ImageReader reader = it.next();
            try {
                reader.setInput(iis, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                return w > 0 && h > 0 ? new int[]{w, h} : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] toPng(byte[] bytes) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
            return ImageIO.write(img, "png", out) ? out.toByteArray() : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String extOf(String path) {
        if (path == null) {
            return "";
        }
        int i = path.lastIndexOf('.');
        return i < 0 ? "" : path.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private String writeFixed(Long reportId, String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw BizException.param("内容为空");
        }
        MntReport r = requireReport(reportId);
        Path dir = ensureDir(r);
        try {
            Files.write(dir.resolve(fileName), bytes);
        } catch (IOException e) {
            throw new BizException("写入 " + fileName + " 失败：" + e.getMessage());
        }
        return fileName;
    }

    // ---------------------------------------------------------------- 包内文件

    /** 包内文件清单（只列一层，照片、json、pdf 都平铺在这里） */
    public List<BundleFileVo> listFiles(Long reportId) {
        MntReport r = requireReport(reportId);
        Path dir = dirIfExists(r);
        List<BundleFileVo> out = new ArrayList<>();
        if (dir == null) {
            return out;
        }
        try (var it = Files.list(dir)) {
            it.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .forEach(p -> out.add(toFileVo(reportId, p)));
        } catch (IOException e) {
            log.warn("列报告包文件失败 report={}：{}", reportId, e.getMessage());
        }
        return out;
    }

    /** 取包内单个文件，文件名必须是包目录下真实存在的一层文件名 */
    public Path file(Long reportId, String fileName) {
        MntReport r = requireReport(reportId);
        Path dir = dirIfExists(r);
        if (dir == null) {
            throw BizException.notFound("报告包目录不存在");
        }
        Path p = dir.resolve(assertPlainName(fileName)).normalize();
        if (!p.startsWith(dir) || !Files.isRegularFile(p)) {
            throw BizException.notFound("文件不存在：" + fileName);
        }
        return p;
    }

    /** 删整份报告时连带清理整个包目录与照片索引 */
    public void deleteBundle(MntReport r) {
        photoMapper.deleteByReport(r.getId());
        Path dir = dirIfExists(r);
        if (dir == null) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 单个文件删不掉不影响业务，GC 会兜底
                }
            });
        } catch (IOException e) {
            log.warn("清理报告包失败 report={}：{}", r.getId(), e.getMessage());
        }
    }

    /** 报告包里所有文件的相对路径前缀，GC 用它判断「目录内文件一律保留」 */
    public String bundlePrefix(MntReport r) {
        return r.getBundlePath() == null || r.getBundlePath().isBlank()
                ? null : r.getBundlePath() + "/";
    }

    // ---------------------------------------------------------------- 内部

    private MntReport requireReport(Long id) {
        MntReport r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("报告不存在或已删除");
        }
        return r;
    }

    private ReportPhotoVo toVo(Long reportId, MntReportPhoto p) {
        ReportPhotoVo v = new ReportPhotoVo();
        v.setId(p.getId());
        v.setPageNo(p.getPageNo());
        v.setSlotNo(p.getSlotNo());
        v.setFileName(p.getFileName());
        v.setBundleName(plainName(p.getFilePath()));
        v.setFilePath(p.getFilePath());
        v.setFileSize(p.getFileSize());
        v.setMd5(p.getMd5());
        v.setCaption(p.getCaption());
        v.setUrl("/api/maintenance/reports/" + reportId + "/bundle/files/"
                + enc(plainName(p.getFilePath())));
        return v;
    }

    private static String plainName(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private BundleFileVo toFileVo(Long reportId, Path p) {
        String name = p.getFileName().toString();
        BundleFileVo v = new BundleFileVo();
        v.setFileName(name);
        v.setKind(kindOf(name));
        try {
            v.setSize(Files.size(p));
            v.setModifiedAt(TS.format(LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(Files.getLastModifiedTime(p).toMillis()), ZoneId.systemDefault())));
        } catch (IOException e) {
            v.setSize(0L);
        }
        v.setUrl("/api/maintenance/reports/" + reportId + "/bundle/files/" + enc(name));
        return v;
    }

    private static String kindOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.startsWith("photo-")) {
            return "photo";
        }
        if (n.endsWith(".json")) {
            return "json";
        }
        if (n.endsWith(".pdf")) {
            return "pdf";
        }
        return "other";
    }

    private static String enc(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** 只允许一层文件名：挡掉 ../ 与目录分隔符 */
    private static String assertPlainName(String name) {
        if (name == null || name.isBlank()
                || name.contains("/") || name.contains("\\") || name.contains("..")
                || name.startsWith(".")) {
            throw BizException.param("非法文件名");
        }
        return name;
    }

    private static String safe(String s, int max) {
        if (s == null) {
            return "";
        }
        String out = s.replaceAll("[^A-Za-z0-9_\\-]", "_").replaceAll("_+", "_");
        if (out.length() > max) {
            out = out.substring(0, max);
        }
        return out.replaceAll("^_+|_+$", "");
    }
}
