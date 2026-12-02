package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.entity.PrjProgress;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PrjProgressMapper extends BaseMapper<PrjProgress> {

    /** 删工程时一并清掉进度记录，避免留下孤儿行（进度表无唯一键，物理删安全） */
    @Delete("DELETE FROM prj_progress WHERE project_id = #{projectId}")
    int deleteByProject(@Param("projectId") long projectId);
}
