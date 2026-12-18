package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.dto.query.CellStat;
import com.company.pm.maintenance.dto.query.GroupStat;
import com.company.pm.maintenance.dto.query.MonthRow;
import com.company.pm.maintenance.entity.MntWork;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 作业表 Mapper。
 *
 * 注意：排程重算需要「真正删掉」不再存在的槽位，因此这里提供物理删除方法
 * （逻辑删除会在唯一键 (year,item_id,month,seq) 上留下垃圾行，导致重建冲突）。
 * 删除动作本身有审计日志兜底，可追溯。
 */
@Mapper
public interface MntWorkMapper extends BaseMapper<MntWork> {

    @Delete("<script>DELETE FROM mnt_work WHERE id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int hardDeleteByIds(@Param("ids") List<Long> ids);

    @Delete("DELETE FROM mnt_work WHERE year=#{year} AND item_id=#{itemId}")
    int hardDeleteByItem(@Param("year") int year, @Param("itemId") Long itemId);

    @Delete("DELETE FROM mnt_work WHERE year=#{year}")
    int hardDeleteByYear(@Param("year") int year);

    /** 年度矩阵单格聚合：每格的总次数 / 已完成 / 延期 / 逾期 */
    @Select("""
            SELECT item_id AS item_id, month AS month,
                   MAX(cycle_code) AS cycle_code,
                   COALESCE(SUM(CASE WHEN status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total,
                   SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done_n,
                   SUM(CASE WHEN status = 'DELAY' THEN 1 ELSE 0 END) AS delay_n,
                   SUM(CASE WHEN status NOT IN ('DONE','CANCEL') AND plan_date < #{today} THEN 1 ELSE 0 END) AS overdue_n
            FROM mnt_work
            WHERE year = #{year} AND deleted = 0
            GROUP BY item_id, month
            """)
    List<CellStat> selectCellStats(@Param("year") int year, @Param("today") LocalDate today);

    /** 年度维保计划：每格内每次作业的周期代码（一格两次时组合成「半月/季度」） */
    @Select("""
            SELECT item_id AS item_id, month AS month, seq AS seq, cycle_code AS cycle_code
            FROM mnt_work
            WHERE year = #{year} AND deleted = 0
            ORDER BY item_id, month, seq
            """)
    List<MonthRow> selectYearCycles(@Param("year") int year);

    /** 概览：全年汇总 */
    @Select("""
            SELECT COALESCE(SUM(CASE WHEN status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total,
                   SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done_n,
                   SUM(CASE WHEN status = 'DELAY' THEN 1 ELSE 0 END) AS delay_n,
                   SUM(CASE WHEN status NOT IN ('DONE','CANCEL') AND plan_date < #{today} THEN 1 ELSE 0 END) AS overdue_n
            FROM mnt_work WHERE year = #{year} AND deleted = 0
            """)
    CellStat selectYearTotal(@Param("year") int year, @Param("today") LocalDate today);

    /** 概览：逐月汇总 */
    @Select("""
            SELECT month AS month, COALESCE(SUM(CASE WHEN status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total_n,
                   SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done_n
            FROM mnt_work WHERE year = #{year} AND deleted = 0
            GROUP BY month ORDER BY month
            """)
    List<MonthRow> selectMonthTotals(@Param("year") int year);

    /** 概览：按系统统计 */
    @Select("""
            SELECT i.system AS grp, COALESCE(SUM(CASE WHEN w.status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total_n,
                   SUM(CASE WHEN w.status = 'DONE' THEN 1 ELSE 0 END) AS done_n,
                   SUM(CASE WHEN w.status = 'DELAY' THEN 1 ELSE 0 END) AS delay_n
            FROM mnt_work w JOIN mnt_item i ON i.id = w.item_id
            WHERE w.year = #{year} AND w.deleted = 0
            GROUP BY i.system ORDER BY total_n DESC
            """)
    List<GroupStat> selectSystemStats(@Param("year") int year);

    /** 概览：按执行方式统计 */
    @Select("""
            SELECT i.mode AS grp, COALESCE(SUM(CASE WHEN w.status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total_n,
                   SUM(CASE WHEN w.status = 'DONE' THEN 1 ELSE 0 END) AS done_n,
                   SUM(CASE WHEN w.status = 'DELAY' THEN 1 ELSE 0 END) AS delay_n
            FROM mnt_work w JOIN mnt_item i ON i.id = w.item_id
            WHERE w.year = #{year} AND w.deleted = 0
            GROUP BY i.mode ORDER BY total_n DESC
            """)
    List<GroupStat> selectModeStats(@Param("year") int year);

    /** 月度维保计划：作业 + 项目属性 + 附件数 */
    @Select("""
            <script>
            SELECT w.id AS id, w.year AS year, w.month AS month, w.seq AS seq, w.half AS half,
                   w.cycle_code AS cycle_code, w.plan_date AS plan_date, w.status AS status,
                   w.done_date AS done_date, w.inspector AS inspector, w.inspector_id AS inspector_id,
                   w.work_order AS work_order,
                   w.note AS note,
                   i.id AS item_id, i.name AS item_name, i.system AS system, i.mode AS mode,
                   i.content AS content, i.owner AS owner, i.vendor AS vendor,
                   i.contract_no AS contract_no,
                   (SELECT COUNT(*) FROM mnt_work_attach a WHERE a.work_id = w.id AND a.deleted = 0) AS attach_n
            FROM mnt_work w JOIN mnt_item i ON i.id = w.item_id
            WHERE w.year = #{year} AND w.deleted = 0
            <if test="month != null">AND w.month = #{month}</if>
            <if test="system != null and system != ''">AND i.system = #{system}</if>
            <if test="mode != null and mode != ''">AND i.mode = #{mode}</if>
            <if test="status != null and status != ''">AND w.status = #{status}</if>
            <if test="itemId != null">AND w.item_id = #{itemId}</if>
            <if test="keyword != null and keyword != ''">
              AND (LOWER(i.name) LIKE LOWER(CONCAT('%', #{keyword}, '%'))
                   OR LOWER(i.content) LIKE LOWER(CONCAT('%', #{keyword}, '%'))
                   OR LOWER(i.owner) LIKE LOWER(CONCAT('%', #{keyword}, '%')))
            </if>
            ORDER BY w.plan_date, i.system, i.name, w.seq
            </script>
            """)
    List<MonthRow> selectMonthRows(@Param("year") int year, @Param("month") Integer month,
                                   @Param("system") String system, @Param("mode") String mode,
                                   @Param("status") String status, @Param("itemId") Long itemId,
                                   @Param("keyword") String keyword);

    /** 待办：今天到期及已逾期未完成 */
    @Select("""
            SELECT w.id AS id, w.plan_date AS plan_date, i.name AS item_name, i.system AS system,
                   w.status AS status, w.month AS month, w.seq AS seq, w.half AS half
            FROM mnt_work w JOIN mnt_item i ON i.id = w.item_id
            WHERE w.year = #{year} AND w.deleted = 0
              AND w.status NOT IN ('DONE','CANCEL') AND w.plan_date <= #{until}
            ORDER BY w.plan_date
            """)
    List<MonthRow> selectDueRows(@Param("year") int year, @Param("until") LocalDate until);

    /** 单个项目的年度计数，用于项目库列表展示完成率 */
    @Select("""
            SELECT item_id AS item_id, COALESCE(SUM(CASE WHEN status <> 'CANCEL' THEN 1 ELSE 0 END), 0) AS total,
                   SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done_n
            FROM mnt_work WHERE year = #{year} AND deleted = 0 GROUP BY item_id
            """)
    List<CellStat> selectItemYearStats(@Param("year") int year);
}
