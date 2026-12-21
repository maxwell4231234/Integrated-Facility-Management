package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchQualification;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchQualificationMapper extends BaseMapper<SchQualification> {

    @Delete("DELETE FROM sch_qualification WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
