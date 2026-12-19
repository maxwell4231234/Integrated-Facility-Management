package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SchVersionMapper extends BaseMapper<SchVersion> {

    /** 月份内下一个版本号 */
    @Select("SELECT COALESCE(MAX(version_no), 0) + 1 FROM sch_version WHERE deleted = 0 AND year = #{year} AND month = #{month}")
    int nextVersionNo(@Param("year") int year, @Param("month") int month);
}
