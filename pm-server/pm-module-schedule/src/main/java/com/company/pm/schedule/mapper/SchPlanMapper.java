package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchPlan;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SchPlanMapper extends BaseMapper<SchPlan> {

    /**
     * 该年月出现过的最大版本号（包含已逻辑删除的草稿版本）。
     * 版本号要求单调递增且永不复用，否则逻辑删除后按 max(version_no) 重新分配会撞唯一索引 uk_sch_plan_version。
     */
    @Select("SELECT COALESCE(MAX(version_no), 0) FROM sch_plan WHERE year = #{year} AND month = #{month}")
    int maxVersionNo(@Param("year") int year, @Param("month") int month);
}
