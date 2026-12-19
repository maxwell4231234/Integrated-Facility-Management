package com.company.pm.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.task.dto.vo.DashboardVo;
import com.company.pm.task.dto.vo.TaskDashStat;
import com.company.pm.task.entity.TskTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface TskTaskMapper extends BaseMapper<TskTask> {

    /** 编号查重含已逻辑删除行（D-H：任务编号不可复用）；excludeId 传 -1 表示不排除 */
    @Select("SELECT COUNT(1) FROM tsk_task WHERE task_no = #{no} AND id != #{excludeId}")
    long countByNo(@Param("no") String no, @Param("excludeId") long excludeId);

    // ---------------------------------------------------------------- 概览聚合（S6-04）

    /** 概要统计一次查询（固定 SQL，不再把整表任务加载进内存） */
    @Select("SELECT COUNT(*) AS total, "
            + "COALESCE(SUM(CASE WHEN status = 'DOING' THEN 1 ELSE 0 END), 0) AS doing, "
            + "COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS done, "
            + "COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'CANCELLED') AND plan_end IS NOT NULL "
            + "  AND plan_end < #{today} THEN 1 ELSE 0 END), 0) AS overdue, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'CANCELLED') AND plan_end IS NOT NULL "
            + "  AND plan_end >= #{today} AND plan_end <= #{end} THEN 1 ELSE 0 END), 0) AS expiring7 "
            + "FROM tsk_task WHERE deleted = 0")
    TaskDashStat selectDashStat(@Param("today") LocalDate today, @Param("end") LocalDate end);

    /** 逐月分布：按计划开始日期（plan_start）的月份，含全部状态；done 为其中已完成数 */
    @Select("SELECT MONTH(plan_start) AS month, COUNT(*) AS total, "
            + "COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS done "
            + "FROM tsk_task WHERE deleted = 0 AND plan_start IS NOT NULL "
            + "GROUP BY MONTH(plan_start)")
    List<DashboardVo.MonthCount> selectMonthly();

    /**
     * 预警清单（未终止且计划结束日 <= today+days，含历史逾期）。
     * 排序：已逾期在前（最久逾期在前），再近 7 天到期（按计划结束日升序）。
     */
    @Select("SELECT * FROM tsk_task WHERE deleted = 0 AND status NOT IN ('DONE', 'CANCELLED') "
            + "AND plan_end IS NOT NULL AND plan_end <= #{end} "
            + "ORDER BY CASE WHEN plan_end < #{today} THEN 0 ELSE 1 END, plan_end ASC, id DESC")
    List<TskTask> selectExpiring(@Param("today") LocalDate today, @Param("end") LocalDate end);

    /** 概览用预警清单 Top20（排序同 selectExpiring） */
    @Select("SELECT * FROM tsk_task WHERE deleted = 0 AND status NOT IN ('DONE', 'CANCELLED') "
            + "AND plan_end IS NOT NULL AND plan_end <= #{end} "
            + "ORDER BY CASE WHEN plan_end < #{today} THEN 0 ELSE 1 END, plan_end ASC, id DESC LIMIT 20")
    List<TskTask> selectExpiringTop(@Param("today") LocalDate today, @Param("end") LocalDate end);
}
