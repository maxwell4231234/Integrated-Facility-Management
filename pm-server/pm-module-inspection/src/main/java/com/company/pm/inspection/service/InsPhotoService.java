package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsPhotoVo;
import com.company.pm.inspection.entity.InsRecordPhoto;
import com.company.pm.inspection.mapper.InsRecordPhotoMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 点检现场照片：上传（暂存）、预览/下载、提交时绑定、过期暂存清理。
 *
 * <p><b>为什么要「暂存」：</b>移动端是「拍照 → 先传 → 填完所有项 → 提交」。
 * 上传那一刻记录还不存在（记录要等提交才落库），所以照片先落一行 {@code record_id} 为空的暂存记录，
 * 提交时再绑定。好处是照片不占请求体、弱网只需重传照片本身，而不是整条记录重传。
 *
 * <p><b>归属校验（断言：拿别人的 photoId 拼记录必须被拒）：</b>
 * 暂存照片只有上传者本人能读、能绑；绑定后随记录走 {@code view} 权限。
 * 校验点放在 {@link #bindToRecord}，S4-04 的提交事务里必须调它 ——
 * 不能只靠前端「只传自己刚传的 id」。
 *
 * <p><b>类型与大小：</b>走 {@code UploadPolicy} 的 {@code inspection/photo} 白名单
 * （jpg/jpeg/png/webp，且校验文件头），非图片一律 1001；单张上限 8MB，
 * 客户端会压到 300KB，服务器这道闸只是防「原图直传 + 批量传」把磁盘打满。
 *
 * <p><b>不删物理文件：</b>文件名是内容 MD5，同一张照片可能被多条记录共用，
 * 任何一方直接删都会误伤别人。清理只删台账行，磁盘交给 {@code FileGcService} 按引用回收
 * （{@code FileRefMapper#insRecordPhoto} 已把本表纳入引用集合）。
 */
@Service
public class InsPhotoService {

    private static final Logger log = LoggerFactory.getLogger(InsPhotoService.class);

    /** 与 {@code UploadPolicy} 里的策略键对应 */
    private static final String BIZ_TYPE = "photo";

    /** 单张上限。客户端压到 300KB 以内，这里留足「原图直传」机型的余量 */
    public static final long MAX_BYTES = 8L * 1024 * 1024;

    /** 暂存照片保留时长：拍了不提交的照片 24 小时后清掉，避免把磁盘吃光 */
    public static final int STAGE_HOURS = 24;

    /** 一条记录最多几张照片（方案 §9 体积控制口径） */
    public static final int MAX_PER_RECORD = 9;

    private static final DateTimeFormatter TAKEN_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InsRecordPhotoMapper photoMapper;
    private final FileStorageService storageService;

    public InsPhotoService(InsRecordPhotoMapper photoMapper, FileStorageService storageService) {
        this.photoMapper = photoMapper;
        this.storageService = storageService;
    }

    // ---------------------------------------------------------------- 上传

    /**
     * 上传一张照片（暂存）。
     *
     * @param file      图片，类型与文件头由 UploadPolicy 校验
     * @param takenAt   拍摄时间（客户端），格式 {@code yyyy-MM-dd HH:mm:ss}，留空取服务器时间；
     *                  客户端时钟不可靠，只作参考，不参与任何判定
     * @param watermark 水印信息 JSON（时间/地点/设备），超长截断，仅存不改
     * @return 暂存照片，{@code recordId} 为空
     */
    @Transactional
    public InsPhotoVo upload(MultipartFile file, String takenAt, String watermark) {
        if (file == null || file.isEmpty()) {
            throw BizException.param("没有收到照片文件");
        }
        if (file.getSize() > MAX_BYTES) {
            throw BizException.param("照片超过 " + (MAX_BYTES / 1024 / 1024)
                    + "MB，请在手机上压缩后重试");
        }
        // 落盘时就做类型校验：非图片（含改名的脚本）在这里 1001，不写一行库
        StoredFile stored = storageService.store(file, InsConstants.MODULE, BIZ_TYPE);

        InsRecordPhoto p = new InsRecordPhoto();
        p.setRecordId(null);
        p.setItemId(null);
        p.setFilePath(stored.getRelPath());
        p.setFileName(stored.getOriginalName());
        p.setMd5(stored.getMd5());
        p.setFileSize(stored.getSize());
        p.setTakenAt(parseTakenAt(takenAt));
        p.setWatermarkJson(trimTo(watermark, 500));
        p.setSortNo(100);
        p.setCreatedBy(currentUserId());
        p.setCreatedAt(LocalDateTime.now());
        photoMapper.insert(p);
        return InsPhotoVo.of(p);
    }

    // ---------------------------------------------------------------- 读

    public InsRecordPhoto getEntity(Long id) {
        InsRecordPhoto p = id == null ? null : photoMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("照片不存在：" + id);
        }
        return p;
    }

    /**
     * 预览/下载前的可见性判定。
     *
     * <ul>
     *   <li>已绑定记录 → 随记录走，有 {@code view} 权限即可看</li>
     *   <li>暂存 → <b>只有上传者本人</b>能看。否则别人拿到 id 就能扒出别人刚拍的照片</li>
     * </ul>
     */
    public InsRecordPhoto requireReadable(Long id) {
        InsRecordPhoto p = getEntity(id);
        if (p.getRecordId() != null) {
            return p;
        }
        if (!Objects.equals(p.getCreatedBy(), currentUserId())) {
            throw BizException.forbidden("这张照片是别人上传的，暂不能查看");
        }
        return p;
    }

    public Path pathOf(InsRecordPhoto p) {
        return storageService.resolve(p.getFilePath());
    }

    /** 某条记录的照片（按 sortNo） */
    public List<InsRecordPhoto> listOfRecord(Long recordId) {
        return photoMapper.selectList(new LambdaQueryWrapper<InsRecordPhoto>()
                .eq(InsRecordPhoto::getRecordId, recordId)
                .orderByAsc(InsRecordPhoto::getSortNo)
                .orderByAsc(InsRecordPhoto::getId));
    }

    // ---------------------------------------------------------------- 绑定（提交时）

    /**
     * 把若干张「我本次上传、尚未绑定」的照片绑到记录上。S4-04 的提交事务里调用。
     *
     * @param recordId 目标记录 id
     * @param itemId   归属的明细 id；null = 任务级照片（如现场全景）
     * @param photoIds 客户端提交上来的 photoId 列表，可为空
     * @param ownerId  当前执行人 id
     * @return 实际绑定条数
     */
    @Transactional
    public int bindToRecord(Long recordId, Long itemId, List<Long> photoIds, Long ownerId) {
        if (photoIds == null || photoIds.isEmpty()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>();
        for (Long id : photoIds) {
            if (id != null && !ids.contains(id)) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return 0;
        }

        List<InsRecordPhoto> photos = photoMapper.selectBatchIds(ids);
        if (photos.size() != ids.size()) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "有照片不存在或已被清理，请重新拍照上传");
        }
        int boundAlready = (int) photos.stream()
                .filter(p -> Objects.equals(p.getRecordId(), recordId))
                .count();
        for (InsRecordPhoto p : photos) {
            if (!Objects.equals(p.getCreatedBy(), ownerId)) {
                // 这就是「拿别人的 photoId 拼记录」的拦截点
                throw BizException.forbidden("照片 " + p.getId() + " 不是本次上传的，不能提交");
            }
            if (p.getRecordId() != null && !Objects.equals(p.getRecordId(), recordId)) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID,
                        "照片 " + p.getId() + " 已绑定到其它记录");
            }
        }
        long existing = photoMapper.selectCount(new LambdaQueryWrapper<InsRecordPhoto>()
                .eq(InsRecordPhoto::getRecordId, recordId));
        if (existing + (photos.size() - boundAlready) > MAX_PER_RECORD) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID,
                    "一条点检记录最多 " + MAX_PER_RECORD + " 张照片，当前已有 " + existing + " 张");
        }

        int n = 0;
        for (InsRecordPhoto p : photos) {
            if (Objects.equals(p.getRecordId(), recordId)) {
                continue;
            }
            photoMapper.update(null, new LambdaUpdateWrapper<InsRecordPhoto>()
                    .eq(InsRecordPhoto::getId, p.getId())
                    .isNull(InsRecordPhoto::getRecordId)
                    .set(InsRecordPhoto::getRecordId, recordId)
                    .set(itemId != null, InsRecordPhoto::getItemId, itemId));
            n++;
        }
        return n;
    }

    // ---------------------------------------------------------------- 清理

    /**
     * 清理过期的暂存照片行（只删台账，磁盘交给 FileGc）。返回删除条数。
     *
     * <p>为什么用「行过期」而不是「无引用就删文件」：暂存行的文件可能已被某条记录引用
     * （同一张照片重复上传时 MD5 相同、路径相同），删文件会误伤。
     */
    @Transactional
    public int purgeStaged(int hours) {
        LocalDateTime before = LocalDateTime.now().minusHours(Math.max(1, hours));
        int n = photoMapper.delete(new LambdaQueryWrapper<InsRecordPhoto>()
                .isNull(InsRecordPhoto::getRecordId)
                .lt(InsRecordPhoto::getCreatedAt, before));
        if (n > 0) {
            log.info("清理过期暂存照片 {} 张（早于 {}）", n, before);
        }
        return n;
    }

    // ---------------------------------------------------------------- 内部

    private static LocalDateTime parseTakenAt(String v) {
        if (!StringUtils.hasText(v)) {
            return null;
        }
        String s = v.trim().replace('T', ' ');
        // 去掉毫秒尾巴，手机端可能带 .123
        int dot = s.indexOf('.');
        if (dot > 0) {
            s = s.substring(0, dot);
        }
        try {
            return LocalDateTime.parse(s, TAKEN_AT);
        } catch (Exception e) {
            // 客户端时钟/格式不可靠：不因为拍摄时间解析不了就拒掉整张照片
            log.debug("拍摄时间格式无法解析，忽略：{}", v);
            return null;
        }
    }

    private static String trimTo(String v, int max) {
        if (!StringUtils.hasText(v)) {
            return null;
        }
        String s = v.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static Long currentUserId() {
        return com.company.pm.common.security.UserContext.userId();
    }
}
