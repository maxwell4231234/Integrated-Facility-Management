package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.dto.vo.DashboardVo;
import com.company.pm.project.dto.vo.ProjectDashStat;
import com.company.pm.project.entity.PrjProject;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface PrjProjectMapper extends BaseMapper<PrjProject> {

    /**
     * 编号占用数。刻意不过滤 deleted：软删的行仍占着 uk_prj_project_no，
     * 只查未删除行会放行、插入时才撞唯一键，报错会退化成 1999。
     * excludeId 传 -1 表示新增。
     */
    @Select("SELECT COUNT(1) FROM prj_project WHERE project_no = #{no} AND id != #{excludeId}")
    long countByNo(@Param("no") String no, @Param("excludeId") long excludeId);

    /**
     * 逾期未完工的工程 id（门户提醒与列表「只看逾期」共用）。
     * 仅在需要落库标记时使用；展示层一律用 PrjConstants.overdue 实时算。
     */
    @Select("SELECT id FROM prj_project WHERE deleted = 0 AND status NOT IN ('DONE', 'ACCEPTED') "
            + "AND plan_end_date IS NOT NULL AND plan_end_date < #{today}")
    List<Long> selectOverdueIds(@Param("today") LocalDate today);

    // ---------------------------------------------------------------- 概览聚合（S6-03）

    /**
     * 概览统计一次查询返回（固定 SQL，不随工程数增长）。
     * 口径与 PrjConstants 对齐：未结项 = 非 DONE/ACCEPTED；stale 的基线 = 最近上报日 → 开工日 → 创建日。
     */
    @Select("SELECT COUNT(*) AS total, "
            + "COALESCE(SUM(CASE WHEN status = 'PLANNING' THEN 1 ELSE 0 END), 0) AS planning, "
            + "COALESCE(SUM(CASE WHEN status = 'BIDDING' THEN 1 ELSE 0 END), 0) AS bidding, "
            + "COALESCE(SUM(CASE WHEN status = 'PREPARING' THEN 1 ELSE 0 END), 0) AS preparing, "
            + "COALESCE(SUM(CASE WHEN status IS NULL OR status NOT IN "
            + "  ('PLANNING', 'BIDDING', 'PREPARING', 'DONE', 'ACCEPTED') THEN 1 ELSE 0 END), 0) AS doing, "
            + "COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS done, "
            + "COALESCE(SUM(CASE WHEN status = 'ACCEPTED' THEN 1 ELSE 0 END), 0) AS accepted, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'ACCEPTED') AND plan_end_date IS NOT NULL "
            + "  AND plan_end_date < #{today} THEN 1 ELSE 0 END), 0) AS overdue, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'ACCEPTED') AND COALESCE(last_report_date, start_date, "
            + "  CAST(created_at AS DATE)) < #{staleBefore} THEN 1 ELSE 0 END), 0) AS stale, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'ACCEPTED') THEN 1 ELSE 0 END), 0) AS open_count, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'ACCEPTED') THEN progress ELSE 0 END), 0) AS progress_sum, "
            + "COALESCE(SUM(amount), 0) AS amount_total, "
            + "COALESCE(SUM(CASE WHEN status NOT IN ('DONE', 'ACCEPTED') THEN amount ELSE 0 END), 0) AS amount_open "
            + "FROM prj_project WHERE deleted = 0")
    ProjectDashStat selectDashStat(@Param("today") LocalDate today, @Param("staleBefore") LocalDate staleBefore);

    /** 资料不全数：必备类别里已上传的类别数 < 必备类别总数（与列表 docGap 筛选同一口径） */
    @Select("<script>SELECT COUNT(*) FROM prj_project p WHERE p.deleted = 0 AND "
            + "(SELECT COUNT(DISTINCT a.category) FROM prj_archive a WHERE a.project_id = p.id AND a.deleted = 0 "
            + "AND a.category IN <foreach collection='categories' item='c' open='(' separator=',' close=')'>#{c}</foreach>) "
            + "&lt; #{size}</script>")
    long countDocGap(@Param("categories") List<String> categories, @Param("size") int size);

    /** 按类型统计个数与金额（排序与 label 在 Service 侧按 PrjConstants.TYPES 固定顺序整理） */
    @Select("SELECT project_type AS type, COUNT(*) AS count, COALESCE(SUM(amount), 0) AS amount "
            + "FROM prj_project WHERE deleted = 0 GROUP BY project_type")
    List<DashboardVo.TypeStat> selectTypeStats();

    /** 逾期清单 Top20（按逾期天数降序 = 计划完工日升序，最多 20 条） */
    @Select("SELECT * FROM prj_project WHERE deleted = 0 AND status NOT IN ('DONE', 'ACCEPTED') "
            + "AND plan_end_date IS NOT NULL AND plan_end_date < #{today} "
            + "ORDER BY plan_end_date ASC, id DESC LIMIT 20")
    List<PrjProject> selectOverdueTop(@Param("today") LocalDate today);

    /** 长期未更新清单 Top20（按基线日升序 = 距今天数降序，最多 20 条） */
    @Select("SELECT * FROM prj_project WHERE deleted = 0 AND status NOT IN ('DONE', 'ACCEPTED') "
            + "AND COALESCE(last_report_date, start_date, CAST(created_at AS DATE)) IS NOT NULL "
            + "AND COALESCE(last_report_date, start_date, CAST(created_at AS DATE)) < #{staleBefore} "
            + "ORDER BY COALESCE(last_report_date, start_date, CAST(created_at AS DATE)) ASC, id DESC LIMIT 20")
    List<PrjProject> selectStaleTop(@Param("staleBefore") LocalDate staleBefore);
}
