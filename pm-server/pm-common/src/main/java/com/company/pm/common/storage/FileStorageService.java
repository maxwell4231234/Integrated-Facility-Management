package com.company.pm.common.storage;

import com.company.pm.common.config.AppProperties;
import com.company.pm.common.exception.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 文件落盘 + Office 转 PDF 预览（LibreOffice headless）。
 * 各业务模块自己维护附件表，物理文件统一走本服务，保证目录结构与预览缓存口径一致。
 *
 * <p>命名与去重：文件名就是内容的 MD5（{@code {md5}.{ext}}），同一个月、同一业务下
 * 重复上传同一个文件只会占一份磁盘，第二次直接复用已有路径。目录里的 MD5 分片
 * 也随之成为「内容寻址」的一部分 —— 拿文件名就能核验文件有没有被改坏。
 *
 * <p>不做物理删除：删除一律只删台账行，磁盘文件交给 FileGcService 按引用关系回收。
 * 原因是 MD5 命名之后同一路径可能被多条记录共用，任何一方直接删都会误伤别人。
 */
@Component
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyyMM");

    private final AppProperties props;
    private volatile Boolean sofficeAvailable;
    /** 并发转换上限：soffice 很吃内存，最多同时 2 个，其余排队/放弃，避免拖垮整机 */
    private final Semaphore convertSlots = new Semaphore(2);
    private static final int CONVERT_WAIT_SECONDS = 30;
    private static final int CONVERT_TIMEOUT_SECONDS = 120;

    public FileStorageService(AppProperties props) {
        this.props = props;
    }

    public StoredFile store(MultipartFile file, String module, String bizType) {
        if (file == null || file.isEmpty()) {
            throw BizException.param("上传文件为空");
        }
        try (InputStream in = file.getInputStream()) {
            return store(in.readAllBytes(), file.getOriginalFilename(), module, bizType);
        } catch (IOException e) {
            throw new BizException("读取上传文件失败：" + e.getMessage());
        }
    }

    public StoredFile store(byte[] bytes, String originalName, String module, String bizType) {
        String name = originalName == null || originalName.isBlank() ? "unnamed" : originalName;
        UploadPolicy.check(module, bizType, name, bytes);
        String ext = extOf(name);
        String md5 = DigestUtils.md5DigestAsHex(bytes);
        // 文件名用 MD5：同月同业务重复上传天然去重，且文件名可自校验
        String rel = Paths.get(module, bizType, YM.format(LocalDate.now()),
                md5.substring(0, 2), md5 + (ext.isEmpty() ? "" : "." + ext))
                .toString().replace('\\', '/');
        Path target = root().resolve(rel);
        try {
            Files.createDirectories(target.getParent());
            // 已存在就不写：内容相同，重写只会浪费 IO 并刷新 mtime
            if (!Files.exists(target)) {
                Files.write(target, bytes);
            }
        } catch (IOException e) {
            throw new BizException("文件写入失败：" + e.getMessage());
        }
        return new StoredFile(rel, name, ext, md5, bytes.length);
    }

    public Path resolve(String relPath) {
        Path p = root().resolve(relPath).normalize();
        if (!p.startsWith(root())) {
            throw BizException.forbidden("非法文件路径");
        }
        return p;
    }

    /**
     * 物理删除一个文件。业务代码不要直接调 —— 删除台账行即可，磁盘文件由
     * {@code FileGcService} 按引用关系回收。这里只给回收任务和运维手工清理用。
     */
    public void delete(String relPath) {
        try {
            Files.deleteIfExists(resolve(relPath));
        } catch (IOException e) {
            log.warn("删除文件失败 {}: {}", relPath, e.getMessage());
        }
    }

    /**
     * 转 PDF，按文件 MD5 缓存。转换不可用或失败返回 null（前端提示“暂不支持预览，请下载查看”）。
     */
    public Path previewPdf(String relPath, String md5) {
        Path src = resolve(relPath);
        if (!Files.exists(src)) {
            return null;
        }
        if ("pdf".equalsIgnoreCase(extOf(relPath))) {
            return src;
        }
        if (!isSofficeAvailable()) {
            return null;
        }
        Path cacheDir = Paths.get(props.getPreviewCache());
        Path cached = cacheDir.resolve(md5 + ".pdf");
        if (Files.exists(cached)) {
            return cached;
        }
        Path tmp = null;
        boolean acquired = false;
        Process p = null;
        try {
            acquired = convertSlots.tryAcquire(CONVERT_WAIT_SECONDS, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("PDF 预览转换排队超时（{}s），先返回暂不支持预览", CONVERT_WAIT_SECONDS);
                return null;
            }
            // 拿到槽位后再看一眼缓存：等锁期间别人可能已经转好了
            if (Files.exists(cached)) {
                return cached;
            }
            Files.createDirectories(cacheDir);
            // 临时目录必须建在缓存目录下（同一文件系统）。建到 /tmp 时与缓存目录跨挂载点，
            // Files.move 会退化成跨设备搬运，在部分环境直接抛「不允许的操作」，预览静默失败。
            tmp = Files.createTempDirectory(cacheDir, "tmp-");
            p = new ProcessBuilder(props.getSoffice(), "--headless", "--norestore",
                    "--convert-to", "pdf", "--outdir", tmp.toString(), src.toString())
                    .redirectErrorStream(true).start();
            boolean done = p.waitFor(CONVERT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!done) {
                log.warn("LibreOffice 转 PDF 超时（{}s），强制结束子进程", CONVERT_TIMEOUT_SECONDS);
                destroyForcibly(p);
                return null;
            }
            if (p.exitValue() != 0) {
                log.warn("LibreOffice 转 PDF 失败，exit={}", p.exitValue());
                return null;
            }
            String base = src.getFileName().toString();
            base = base.contains(".") ? base.substring(0, base.lastIndexOf('.')) : base;
            Path out = tmp.resolve(base + ".pdf");
            if (!Files.exists(out)) {
                return null;
            }
            try {
                Files.move(out, cached, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                // 同文件系统仍失败时退回「先复制再删」，比直接放弃预览强
                Files.copy(out, cached, StandardCopyOption.REPLACE_EXISTING);
            }
            return cached;
        } catch (Exception e) {
            if (p != null && p.isAlive()) {
                destroyForcibly(p);
            }
            log.warn("转 PDF 异常：{}", e.getMessage());
            return null;
        } finally {
            if (acquired) {
                convertSlots.release();
            }
            deleteQuietly(tmp);
        }
    }

    /** 强杀子进程（超时/异常路径），不等待其自然退出 */
    private void destroyForcibly(Process p) {
        try {
            p.destroyForcibly();
            p.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // 进程已退出
        }
    }

    /** 递归删除临时转换目录，失败只记日志 */
    private void deleteQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 临时文件删不掉不影响业务
                }
            });
        } catch (IOException e) {
            log.debug("清理临时目录失败 {}：{}", dir, e.getMessage());
        }
    }

    public boolean isSofficeAvailable() {
        if (sofficeAvailable == null) {
            synchronized (this) {
                if (sofficeAvailable == null) {
                    Process p = null;
                    try {
                        p = new ProcessBuilder(props.getSoffice(), "--version").start();
                        boolean done = p.waitFor(10, TimeUnit.SECONDS);
                        if (!done) {
                            destroyForcibly(p);
                        }
                        sofficeAvailable = done && p.exitValue() == 0;
                    } catch (Exception e) {
                        if (p != null && p.isAlive()) {
                            destroyForcibly(p);
                        }
                        sofficeAvailable = false;
                    }
                    if (!sofficeAvailable) {
                        log.warn("未检测到 LibreOffice(soffice)，Office 附件将无法在线预览");
                    }
                }
            }
        }
        return sofficeAvailable;
    }

    public static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase();
    }

    public Path root() {
        Path r = Paths.get(props.getAttachmentRoot()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(r);
        } catch (IOException ignored) {
        }
        return r;
    }
}
