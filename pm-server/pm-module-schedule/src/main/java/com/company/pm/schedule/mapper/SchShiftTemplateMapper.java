package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchShiftTemplate;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchShiftTemplateMapper extends BaseMapper<SchShiftTemplate> {

    @Delete("DELETE FROM sch_shift_template WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
