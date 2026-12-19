package com.company.pm.common.storage;

import com.company.pm.common.exception.BizException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 上传策略：按 module/bizType 决定允许的扩展名，并对图片、PDF 做文件头校验。
 *
 * <p>为什么需要这一层：前端 el-upload 的 accept 只是「文件选择框的过滤提示」，
 * 用 curl 直接 POST 一个 .sh 一样能进来。不校验就等于把服务器当网盘用，
 * 而且过不了等保的「上传文件类型限制」条款。
 *
 * <p>策略是白名单制：没登记的 module/bizType 走通用白名单（图片 + Office + PDF +
 * 纯文本 + 压缩包），脚本类一律不在任何白名单里。
 */
public final class UploadPolicy {

    private UploadPolicy() {
    }

    /** 图片：可在线预览 */
    private static final Set<String> IMAGE = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp");

    /** 现场照片：只收浏览器能直接显示、且手机相机常见的格式 */
    private static final Set<String> PHOTO = Set.of("jpg", "jpeg", "png", "webp");

    /** 扫描件常用但浏览器不能直接显示的图片格式 */
    private static final Set<String> IMAGE_EXT = Set.of("tif", "tiff", "heic");

    /** Office 三件套 + WPS 三件套：可转 PDF 预览（与 DocConstants.isOffice 口径一致） */
    private static final Set<String> OFFICE = Set.of("doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "wps", "et", "dps");

    /** 纯文本 */
    private static final Set<String> TEXT = Set.of("txt", "csv", "md");

    /** 压缩包：施工资料常见 */
    private static final Set<String> ARCHIVE = Set.of("zip", "rar", "7z");

    /** 通用白名单：新业务没登记时用它，宁松不严，但不能有脚本 */
    private static final Set<String> GENERAL = union(IMAGE, IMAGE_EXT, OFFICE, TEXT, ARCHIVE, Set.of("pdf"));

    /**
     * 按业务的精细白名单。键是 {@code module/bizType}。
     * 只在需要收紧时登记，例如照片页只允许图片。
     */
    private static final Map<String, Set<String>> POLICIES = new LinkedHashMap<>();

    static {
        // 维保作业附件：照片、报告扫描件、其他资料
        POLICIES.put("maintenance/work", union(IMAGE, IMAGE_EXT, OFFICE, Set.of("pdf")));
        // 维保报告照片：只允许图片，且必须是可显示格式
        POLICIES.put("maintenance/report", PHOTO);
        // 培训计划 / 记录附件
        POLICIES.put("training/plan", union(IMAGE, IMAGE_EXT, OFFICE, Set.of("pdf")));
        POLICIES.put("training/record", union(IMAGE, IMAGE_EXT, OFFICE, Set.of("pdf")));
        // 合同扫描件
        POLICIES.put("contract/contract", union(IMAGE, IMAGE_EXT, OFFICE, Set.of("pdf")));
        // 工程现场照片：只允许图片
        POLICIES.put("project/photo", PHOTO);
        // 工程施工资料：允许压缩包（竣工资料常打包）
        POLICIES.put("project/doc", union(IMAGE, IMAGE_EXT, OFFICE, TEXT, ARCHIVE, Set.of("pdf")));
        // 作业文件版本：正文以 Office/PDF 为主，也允许图片版
        POLICIES.put("doc/version", union(IMAGE, OFFICE, Set.of("pdf")));
        // 设备台账附件：铭牌照、合格证、说明书、验收单
        POLICIES.put("equipment/asset", union(IMAGE, IMAGE_EXT, OFFICE, TEXT, ARCHIVE, Set.of("pdf")));
        // 供应商资质扫描件：证照以图片/PDF 为主，偶尔是 Office
        POLICIES.put("supplier/qual", union(IMAGE, IMAGE_EXT, OFFICE, Set.of("pdf")));
        // 点检现场照片：手机相机直出，只收浏览器能直接显示的格式（与维保报告同口径）
        POLICIES.put("inspection/photo", PHOTO);
    }

    public static Set<String> allowed(String module, String bizType) {
        return POLICIES.getOrDefault(key(module, bizType), GENERAL);
    }

    /**
     * 校验文件名与内容。不通过直接抛 1001，让调用方在写盘前就失败。
     *
     * @param module   模块编码
     * @param bizType  业务类型
     * @param fileName 原始文件名
     * @param bytes    文件内容，用于文件头校验；传 null 只校验扩展名
     */
    public static void check(String module, String bizType, String fileName, byte[] bytes) {
        String ext = FileStorageService.extOf(fileName == null ? "" : fileName);
        if (ext.isEmpty()) {
            throw BizException.param("文件没有扩展名，无法判断类型：" + fileName);
        }
        Set<String> allowed = allowed(module, bizType);
        if (!allowed.contains(ext)) {
            throw BizException.param("不支持的文件类型 ." + ext + "，允许：" + String.join("、", allowed));
        }
        if (bytes != null && bytes.length > 0) {
            checkMagic(ext, bytes);
        }
    }

    /**
     * 文件头校验：只针对「声称是图片/PDF」的文件。
     * 目的不是防病毒，而是拦住「把 shell 脚本改名成 .jpg」这类绕过。
     */
    private static void checkMagic(String ext, byte[] b) {
        boolean ok = switch (ext) {
            case "jpg", "jpeg" -> head(b, 0xFF, 0xD8, 0xFF);
            case "png" -> head(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "gif" -> head(b, 0x47, 0x49, 0x46, 0x38);
            case "bmp" -> head(b, 0x42, 0x4D);
            case "webp" -> b.length >= 12 && head(b, 0x52, 0x49, 0x46, 0x46)
                    && ascii(b, 8, "WEBP");
            case "tif", "tiff" -> head(b, 0x49, 0x49, 0x2A, 0x00) || head(b, 0x4D, 0x4D, 0x00, 0x2A);
            case "pdf" -> ascii(b, 0, "%PDF");
            // Office 新格式是 zip（PK\x03\x04），老格式是 OLE（D0 CF 11 E0）
            case "docx", "xlsx", "pptx" -> head(b, 0x50, 0x4B);
            case "doc", "xls", "ppt", "wps", "et", "dps" -> head(b, 0xD0, 0xCF, 0x11, 0xE0)
                    || head(b, 0x50, 0x4B);
            case "zip" -> head(b, 0x50, 0x4B);
            case "rar" -> head(b, 0x52, 0x61, 0x72, 0x21);
            case "7z" -> head(b, 0x37, 0x7A, 0xBC, 0xAF);
            default -> true;
        };
        if (!ok) {
            throw BizException.param("文件内容与扩展名 ." + ext + " 不符，已拒绝上传");
        }
    }

    private static boolean head(byte[] b, int... sig) {
        if (b.length < sig.length) {
            return false;
        }
        for (int i = 0; i < sig.length; i++) {
            if ((b[i] & 0xFF) != sig[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean ascii(byte[] b, int offset, String sig) {
        if (b.length < offset + sig.length()) {
            return false;
        }
        for (int i = 0; i < sig.length(); i++) {
            if (b[offset + i] != (byte) sig.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static String key(String module, String bizType) {
        return (module == null ? "" : module.toLowerCase(Locale.ROOT)) + "/"
                + (bizType == null ? "" : bizType.toLowerCase(Locale.ROOT));
    }

    @SafeVarargs
    private static Set<String> union(Set<String>... sets) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (Set<String> s : sets) {
            out.addAll(s);
        }
        return java.util.Collections.unmodifiableSet(out);
    }
}
