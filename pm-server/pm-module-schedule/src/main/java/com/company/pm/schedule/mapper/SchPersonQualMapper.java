package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchPersonQual;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchPersonQualMapper extends BaseMapper<SchPersonQual> {

    @Delete("DELETE FROM sch_person_qual WHERE person_id = #{personId}")
    int deleteByPerson(@Param("personId") Long personId);
}
