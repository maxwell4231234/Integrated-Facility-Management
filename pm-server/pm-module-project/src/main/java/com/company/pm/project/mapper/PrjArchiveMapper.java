package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.entity.PrjArchive;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrjArchiveMapper extends BaseMapper<PrjArchive> {

    /** 删工程时一并删资料行（文件在 Service 里先删） */
    @Delete("DELETE FROM prj_archive WHERE project_id = #{projectId}")
    int deleteByProject(@Param("projectId") long projectId);
}
