package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchRestRule;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchRestRuleMapper extends BaseMapper<SchRestRule> {

    @Delete("DELETE FROM sch_rest_rule WHERE id = #{id}")
    int deletePhysical(@Param("id") Long id);
}
