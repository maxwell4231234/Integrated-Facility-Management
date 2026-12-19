package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchSchedule;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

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

    /** 重新生成时只清本次所选「岗位 × 班次」范围，保留同岗位其他班次与范围外岗位的排班格 */
    @Delete("<script>DELETE FROM sch_schedule WHERE year = #{year} AND month = #{month} " +
            "AND post_id IN <foreach collection='postIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach> " +
            "AND shift_id IN <foreach collection='shiftIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></script>")
    int deleteScope(@Param("year") int year, @Param("month") int month,
                    @Param("postIds") java.util.List<Long> postIds,
                    @Param("shiftIds") java.util.List<Long> shiftIds);

    /** 调岗同步：把该人员当前月及以后月份的排班归属岗位改成新岗位，历史月份保留原岗位 */
    @Update("UPDATE sch_schedule SET post_id = #{postId} WHERE staff_id = #{staffId} AND deleted = 0 " +
            "AND (year > #{year} OR (year = #{year} AND month >= #{month}))")
    int updatePostFromMonth(@Param("staffId") long staffId, @Param("postId") long postId,
                            @Param("year") int year, @Param("month") int month);
}
