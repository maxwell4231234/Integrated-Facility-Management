package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchTeam;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchTeamMapper extends BaseMapper<SchTeam> {

    @Delete("DELETE FROM sch_team WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
