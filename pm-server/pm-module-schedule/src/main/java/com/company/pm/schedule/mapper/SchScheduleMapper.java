package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchSchedule;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchScheduleMapper extends BaseMapper<SchSchedule> {

    /** 重新生成前清空当月：必须物理删除，逻辑删除的旧行会撞 (year,month,day,staff_id) 唯一键 */
    @Delete("DELETE FROM sch_schedule WHERE year = #{year} AND month = #{month}")
    int deleteByMonth(@Param("year") int year, @Param("month") int month);

    /** 置休：单人单天物理删除，理由同上 */
    @Delete("DELETE FROM sch_schedule WHERE year = #{year} AND month = #{month} " +
            "AND day = #{day} AND staff_id = #{staffId}")
    int deleteCell(@Param("year") int year, @Param("month") int month,
                   @Param("day") int day, @Param("staffId") long staffId);
}
