package com.company.pm.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.doc.dto.vo.DocDashStat;
import com.company.pm.doc.dto.vo.DocDashboardVo;
import com.company.pm.doc.entity.DocFile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface DocFileMapper extends BaseMapper<DocFile> {

    /**
     * 编号占用数。刻意不过滤 deleted：软删的行仍占着 uk_doc_file_no，
     * 只查未删除行会放行、插入时才撞唯一键，最后退化成 1999。
     * excludeId 传 -1 表示新增。
     */
    @Select("SELECT COUNT(1) FROM doc_file WHERE file_no = #{no} AND id != #{excludeId}")
    long countByNo(@Param("no") String no, @Param("excludeId") long excludeId);

    /**
     * 与维保作业匹配的已发布文件：类别命中，且适用岗位按「、」拆分后精确命中给定岗位
     * （适用岗位为空的视为通用文件；post=电工 不会误中「维修电工学徒」）。
     * 分隔符兼容中文逗号 / 英文逗号并去掉空格；列别名统一下划线，H2 DATABASE_TO_LOWER 会把驼峰降成小写。
     */
    @Select("<script>"
            + "SELECT * FROM doc_file WHERE deleted = 0 AND status = 'ACTIVE' "
            + "<if test='category != null and category != \"\"'> AND category = #{category} </if>"
            + "<if test='post != null and post != \"\"'> AND (apply_post IS NULL OR apply_post = '' "
            + "  OR LOCATE(CONCAT('、', #{post}, '、'), CONCAT('、', "
            + "    REPLACE(REPLACE(REPLACE(apply_post, '，', '、'), ',', '、'), ' ', ''), '、')) > 0) </if>"
            + "ORDER BY effective_date DESC, id DESC LIMIT #{limit}"
            + "</script>")
    List<DocFile> selectMatch(@Param("category") String category,
                              @Param("post") String post,
                              @Param("limit") int limit);

    // ---------------------------------------------------------------- 概览聚合（S6-05）

    /** 概览统计一次 SQL（不加载全表）；missingFile 排除已作废，与默认列表口径一致 */
    @Select("SELECT COUNT(*) AS total, "
            + "COALESCE(SUM(CASE WHEN status = 'ACTIVE' THEN 1 ELSE 0 END), 0) AS active, "
            + "COALESCE(SUM(CASE WHEN status IS NULL OR status NOT IN ('ACTIVE', 'OBSOLETE') THEN 1 ELSE 0 END), 0) AS draft, "
            + "COALESCE(SUM(CASE WHEN status = 'OBSOLETE' THEN 1 ELSE 0 END), 0) AS obsolete, "
            + "COALESCE(SUM(CASE WHEN (status IS NULL OR status <> 'OBSOLETE') "
            + "  AND (version_no IS NULL OR version_no = 0) THEN 1 ELSE 0 END), 0) AS missing_file, "
            + "COALESCE(SUM(CASE WHEN status = 'ACTIVE' AND publish_date IS NOT NULL "
            + "  AND publish_date >= #{recentFrom} THEN 1 ELSE 0 END), 0) AS recent_published "
            + "FROM doc_file WHERE deleted = 0")
    DocDashStat selectDashStat(@Param("recentFrom") LocalDate recentFrom);

    /** 按类别统计（含全部状态，与 total 同口径） */
    @Select("SELECT category AS code, COUNT(*) AS count FROM doc_file WHERE deleted = 0 GROUP BY category")
    List<DocDashboardVo.CategoryStat> selectCategoryCounts();
}
