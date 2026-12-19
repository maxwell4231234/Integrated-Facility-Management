package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.entity.PrjProgress;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrjProgressMapper extends BaseMapper<PrjProgress> {

    /** 删工程时一并逻辑删进度记录，保留审计与历史可追溯（照片路径随 deleted=0 释放给 GC） */
    @Update("UPDATE prj_progress SET deleted = 1 WHERE project_id = #{projectId} AND deleted = 0")
    int deleteByProject(@Param("projectId") long projectId);
}
