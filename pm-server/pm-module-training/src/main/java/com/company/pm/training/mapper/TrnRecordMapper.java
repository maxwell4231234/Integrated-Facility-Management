package com.company.pm.training.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.training.dto.query.PlanStat;
import com.company.pm.training.entity.TrnRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TrnRecordMapper extends BaseMapper<TrnRecord> {

    /**
     * 按计划聚合实施情况（一次查全，列表里再按 planId 取，避免 N+1）。
     * cnt=实施次数，last_date=最近实施日期，attendee_total=累计参训人次。
     *
     * 注意：别名必须用下划线。H2 开了 DATABASE_TO_LOWER，驼峰别名会被降成全小写，
     * 与 mapUnderscoreToCamelCase 对不上，字段会静默为 null。
     */
    @Select("""
            SELECT r.plan_id AS plan_id,
                   COUNT(*) AS cnt,
                   MAX(r.actual_date) AS last_date,
                   COALESCE(SUM(r.attendee_count), 0) AS attendee_total
            FROM trn_record r
            JOIN trn_plan p ON p.id = r.plan_id AND p.deleted = 0
            WHERE r.deleted = 0 AND p.year = #{year}
            GROUP BY r.plan_id
            """)
    List<PlanStat> selectPlanStats(@Param("year") int year);

    /**
     * 按「计划 + 月份」聚合实施次数，矩阵逐格判断「完成」用。
     * 月份从 actual_date 里取，兼容 H2（MODE=MySQL）与 MariaDB/MySQL 的 MONTH()。
     */
    @Select("""
            SELECT r.plan_id AS plan_id,
                   MONTH(r.actual_date) AS month,
                   COUNT(*) AS cnt
            FROM trn_record r
            JOIN trn_plan p ON p.id = r.plan_id AND p.deleted = 0
            WHERE r.deleted = 0 AND p.year = #{year}
            GROUP BY r.plan_id, MONTH(r.actual_date)
            """)
    List<PlanMonthCount> selectMonthCounts(@Param("year") int year);

    /** 按计划全量统计实施记录数（含所有创建人，不受数据范围影响）：删计划/撤回门禁用 */
    @Select("SELECT COUNT(1) FROM trn_record WHERE plan_id = #{planId} AND deleted = 0")
    long countByPlanAll(@Param("planId") Long planId);

    /** 计划 × 月份 的实施次数（矩阵用） */
    @lombok.Data
    class PlanMonthCount {
        private Long planId;
        private Integer month;
        private Integer cnt;
    }
}
