package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchPosition;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchPositionMapper extends BaseMapper<SchPosition> {

    @Delete("DELETE FROM sch_position WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
