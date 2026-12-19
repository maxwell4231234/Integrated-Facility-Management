package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.entity.PrjArchive;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrjArchiveMapper extends BaseMapper<PrjArchive> {

    /** 删工程时一并逻辑删资料行（物理文件交给 FileGcService 回收） */
    @Update("UPDATE prj_archive SET deleted = 1 WHERE project_id = #{projectId} AND deleted = 0")
    int deleteByProject(@Param("projectId") long projectId);
}
