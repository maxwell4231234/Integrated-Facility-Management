package com.company.pm.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.doc.entity.DocFile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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
     * 与维保作业匹配的已发布文件：类别命中，且适用岗位包含给定岗位（为空则只看类别）。
     * 自定义 SQL 的列别名一律用下划线——H2 的 DATABASE_TO_LOWER 会把驼峰别名降成全小写。
     */
    @Select("<script>"
            + "SELECT id, file_no, name, category, apply_post, version_no, publish_date, effective_date, status "
            + "FROM doc_file WHERE deleted = 0 AND status = 'ACTIVE' "
            + "<if test='category != null and category != \"\"'> AND category = #{category} </if>"
            + "<if test='post != null and post != \"\"'> AND (apply_post IS NULL OR apply_post = '' OR apply_post LIKE CONCAT('%', #{post}, '%')) </if>"
            + "ORDER BY effective_date DESC, id DESC LIMIT #{limit}"
            + "</script>")
    List<DocFile> selectMatch(@Param("category") String category,
                              @Param("post") String post,
                              @Param("limit") int limit);
}
