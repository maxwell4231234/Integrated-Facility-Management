package com.company.pm.boot.file;

import com.company.pm.common.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

/**
 * 预览缓存轮转。
 *
 * <p>缓存目录里只有 Office 转出来的 {@code {md5}.pdf}，是纯派生数据 ——
 * 删了下次预览会自动重建，所以轮转策略可以很简单：按最后访问/修改时间清超期文件。
 *
 * <p>为什么要清：一个 50MB 的 xlsx 转出来可能几十页 PDF，几百个附件就能把缓存堆到几个 G。
 * 之前没有轮转，目录只增不减。
 *
 * <p>注意 {@code tmp-*} 临时目录也在这里：正常流程会自己删，但如果进程被 kill 会留下残骸，
 * 所以顺带把超期的临时目录一并清掉。
 */
@Service
public class PreviewCacheService {

    private static final Logger log = LoggerFactory.getLogger(PreviewCacheService.class);

    private final AppProperties props;

    public PreviewCacheService(AppProperties props) {
        this.props = props;
    }

    /** 按配置清理 */
    public CleanResult clean() {
        return clean(props.getPreviewCacheDays());
    }

    public CleanResult clean(int days) {
        long t0 = System.currentTimeMillis();
        CleanResult r = new CleanResult();
        r.setKeepDays(days);
        Path dir = Paths.get(props.getPreviewCache());
        if (!Files.isDirectory(dir)) {
            r.setCostMs(System.currentTimeMillis() - t0);
            return r;
        }
        Instant cutoff = Instant.now().minus(Math.max(1, days), ChronoUnit.DAYS);
        try (Stream<Path> list = Files.list(dir)) {
            List<Path> entries = list.toList();
            for (Path p : entries) {
                String name = p.getFileName().toString();
                boolean isTmp = name.startsWith("tmp-");
                boolean isPdf = name.toLowerCase().endsWith(".pdf");
                if (!isTmp && !isPdf) {
                    continue;
                }
                r.setScanned(r.getScanned() + 1);
                try {
                    long mtime = Files.getLastModifiedTime(p).toMillis();
                    if (mtime > cutoff.toEpochMilli()) {
                        continue;
                    }
                    long size = Files.isDirectory(p) ? 0 : Files.size(p);
                    deleteRecursively(p);
                    r.setDeleted(r.getDeleted() + 1);
                    r.setBytes(r.getBytes() + size);
                } catch (IOException e) {
                    log.debug("清理缓存失败 {}：{}", p, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("预览缓存轮转失败：{}", e.getMessage());
        }
        r.setCostMs(System.currentTimeMillis() - t0);
        return r;
    }

    /** 当前缓存占用，给运维看 */
    public long usage() {
        Path dir = Paths.get(props.getPreviewCache());
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0L;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    private void deleteRecursively(Path p) throws IOException {
        if (Files.isDirectory(p)) {
            try (Stream<Path> walk = Files.walk(p)) {
                for (Path x : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(x);
                }
            }
        } else {
            Files.deleteIfExists(p);
        }
    }
}
