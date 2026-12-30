package com.company.pm.doc.constant;

import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 文件管理模块常量（原「作业文件」，1.3.21 更名，模块编码 doc 不变）。
 *
 * 口径：
 * - 一份 doc_file = 一份文件台账（编号唯一）；doc_version = 该文件的一个历史版本，version_no 从 1 递增。
 * - doc_file.version_no / ver_* 是冗余字段，永远指向最新上传的那一版；历史版本只在 doc_version 里。
 * - 状态三态：DRAFT「待发布」→ ACTIVE「已发布」→ OBSOLETE「已作废」。
 *   上传新版会把已发布文件打回 DRAFT（内容变了就要重新发布），发布需管理密码并生成归档 PDF。
 * - 「作废」不删除任何数据，只改状态；默认列表不展示作废文件，显式按状态筛选仍可查历史。
 * - 类别：doc_category 表（可自定义）；内置 GUIDE/RULE/EMERGENCY 沿用旧编码，旧数据零迁移。
 * - 文件夹：doc_folder 表（parent_id 根为 0，path 物化路径，最大 5 级）；doc_file.folder_id
 *   默认 0 = 根目录，只是逻辑归属，物理文件仍按 MD5 落盘在 doc/version/... 不变。
 */
public final class DocConstants {

    private DocConstants() {
    }

    /** 模块编码，必须与 ModuleCode.DOC.code 一致；写成字面量是因为注解属性要求编译期常量 */
    public static final String MODULE = "doc";

    /** 子模块权限码：与 PermissionCatalog 的登记一一对应，注解用这些而不是 MODULE */
    public static final String SUB_FILES = MODULE + ".files";

    /** 归档前缀：随模块中文名走（ModuleCode.DOC.label = 文件管理） */
    public static final String ARCHIVE_LABEL = "文件管理";

    // ---------------------------------------------------------------- 类别

    /** 内置类别编码（种子固定在 sql/18 与 schema-h2.sql，不改；新类别由后端生成 CAT-%04d） */
    public static final String CAT_GUIDE = "GUIDE";
    public static final String CAT_RULE = "RULE";
    public static final String CAT_EMERGENCY = "EMERGENCY";

    /** 内置类别（仅作种子/兜底文案；运行期类别以 doc_category 表为准） */
    public static final Map<String, String> CATEGORIES = new LinkedHashMap<>();

    static {
        CATEGORIES.put(CAT_GUIDE, "作业指导书");
        CATEGORIES.put(CAT_RULE, "操作规程");
        CATEGORIES.put(CAT_EMERGENCY, "应急预案");
    }

    // ---------------------------------------------------------------- 文件夹

    /** 文件夹最大层级（根=1），写入/移动前校验 */
    public static final int MAX_FOLDER_DEPTH = 5;

    /** 文件夹名称最大长度（含空白裁剪后） */
    public static final int MAX_FOLDER_NAME = 50;

    /** 根目录（doc_file.folder_id / doc_folder.parent_id 的根值） */
    public static final long ROOT_FOLDER = 0L;

    // ---------------------------------------------------------------- 状态

    public static final String ST_DRAFT = "DRAFT";
    public static final String ST_ACTIVE = "ACTIVE";
    public static final String ST_OBSOLETE = "OBSOLETE";

    public static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put(ST_DRAFT, "待发布");
        STATUS_LABELS.put(ST_ACTIVE, "已发布");
        STATUS_LABELS.put(ST_OBSOLETE, "已作废");
    }

    /** 允许在线预览的图片扩展名 */
    public static boolean isImage(String ext) {
        return "png".equals(ext) || "jpg".equals(ext) || "jpeg".equals(ext)
                || "gif".equals(ext) || "webp".equals(ext) || "bmp".equals(ext);
    }

    /**
     * 文件管理版本允许上传的扩展名（与 UploadPolicy 的 doc/version 策略、前端 accept 保持一致）：
     * PDF + Office 三件套 + WPS 三件套 + 可在线预览图片。
     */
    public static final String UPLOAD_ACCEPT =
            ".pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.wps,.et,.dps,.jpg,.jpeg,.png,.gif,.webp,.bmp";

    /** 需要 LibreOffice 转 PDF 才能预览的扩展名 */
    public static boolean isOffice(String ext) {
        return "doc".equals(ext) || "docx".equals(ext) || "xls".equals(ext)
                || "xlsx".equals(ext) || "ppt".equals(ext) || "pptx".equals(ext)
                || "wps".equals(ext) || "et".equals(ext) || "dps".equals(ext);
    }

    public static boolean isCategory(String code) {
        return code != null && CATEGORIES.containsKey(code);
    }

    public static boolean isStatus(String code) {
        return code != null && STATUS_LABELS.containsKey(code);
    }

    public static String categoryLabel(String code) {
        return CATEGORIES.getOrDefault(code, code == null ? "" : code);
    }

    public static String statusLabel(String code) {
        return STATUS_LABELS.getOrDefault(code, code == null ? "" : code);
    }

    /** 文件扩展名（小写，不含点） */
    public static String extOf(String name) {
        if (name == null) {
            return "";
        }
        String base = Paths.get(name).getFileName().toString();
        int i = base.lastIndexOf('.');
        return i < 0 ? "" : base.substring(i + 1).toLowerCase();
    }
}
