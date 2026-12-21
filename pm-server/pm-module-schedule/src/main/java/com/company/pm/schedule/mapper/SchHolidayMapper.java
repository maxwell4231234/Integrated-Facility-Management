package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchHoliday;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchHolidayMapper extends BaseMapper<SchHoliday> {

    @Delete("DELETE FROM sch_holiday WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
