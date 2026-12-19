package com.company.pm.boot.file.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 文件回收专用的只读查询。
 *
 * <p>为什么要单独一个 mapper：GC 要一次性拿到「全系统所有被引用的相对路径」，
 * 如果分散到各模块的 Service 里去查，就得给 8 个模块各加一个方法、再依赖 8 个 Service。
 * 这里直接用一句 SQL 把路径捞出来，跨模块但不跨业务，改动面最小。
 *
 * <p>注意：这里全部带 {@code deleted = 0}。软删除的行不算引用 —— 这正是回收的依据。
 */
@Mapper
public interface FileRefMapper {

    @Select("SELECT file_path FROM mnt_work_attach WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> mntWorkAttach();

    @Select("SELECT file_path FROM trn_attach WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> trnAttach();

    @Select("SELECT file_path FROM ctr_contract WHERE deleted = 0 "
            + "AND file_path IS NOT NULL AND file_path <> ''")
    List<String> ctrContract();

    @Select("SELECT file_path FROM prj_archive WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> prjArchive();

    /** 现场照片是逗号分隔的多路径，取出来在 Java 里拆 */
    @Select("SELECT photo_paths FROM prj_progress WHERE deleted = 0 "
            + "AND photo_paths IS NOT NULL AND photo_paths <> ''")
    List<String> prjProgressPhotoPaths();

    @Select("SELECT file_path FROM doc_version WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> docVersion();

    @Select("SELECT file_path FROM eqp_attach WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> eqpAttach();

    @Select("SELECT file_path FROM tsk_deliverable WHERE deleted = 0 "
            + "AND file_path IS NOT NULL AND file_path <> ''")
    List<String> tskDeliverableFilePaths();

    /** 任务进度现场照片，逗号分隔的多路径 */
    @Select("SELECT photo_paths FROM tsk_progress WHERE deleted = 0 "
            + "AND photo_paths IS NOT NULL AND photo_paths <> ''")
    List<String> tskProgressPhotoPaths();

    @Select("SELECT file_path FROM mnt_report_photo WHERE deleted = 0 AND file_path IS NOT NULL")
    List<String> mntReportPhoto();

    /**
     * 点检记录照片。这张表没有 deleted 列（照片一经提交不单独删，删记录整条走），
     * 且暂存照片（record_id 为空）也算引用 —— 上传完还没提交的那几十秒不能被 GC 抢走。
     */
    @Select("SELECT file_path FROM ins_record_photo WHERE file_path IS NOT NULL")
    List<String> insRecordPhoto();

    /** 报告包目录：目录内所有文件一律保留（照片、json、pdf 平铺在里面，不逐条登记） */
    @Select("SELECT bundle_path FROM mnt_report WHERE deleted = 0 "
            + "AND bundle_path IS NOT NULL AND bundle_path <> ''")
    List<String> mntReportBundlePaths();
}
