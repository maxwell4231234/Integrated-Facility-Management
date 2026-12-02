package com.company.pm.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.doc.entity.DocVersion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocVersionMapper extends BaseMapper<DocVersion> {

    /** 当前最大版本号（没有版本时返回 null，Service 按 0 处理） */
    @Select("SELECT MAX(version_no) FROM doc_version WHERE file_id = #{fileId} AND deleted = 0")
    Integer maxVersionNo(@Param("fileId") Long fileId);

    /** 删整份文件时物理清理版本行：(file_id, version_no) 有唯一键，逻辑删除会一直占位 */
    @Delete("DELETE FROM doc_version WHERE file_id = #{fileId}")
    int deleteByFile(@Param("fileId") Long fileId);
}
