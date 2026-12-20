package com.company.pm.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.contract.dto.vo.ContractDashStat;
import com.company.pm.contract.dto.vo.DashboardVo;
import com.company.pm.contract.entity.CtrContract;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Mapper
public interface CtrContractMapper extends BaseMapper<CtrContract> {

    /**
     * 批量刷新：列出「库里还是 ACTIVE 但到期日已过」的合同 id。
     * 必须限定 status = 'ACTIVE'，否则已置为 EXPIRED 的行每次都会被再次选中，
     * refresh-status 的 changed 永远归不了零（看起来像没生效）。
     */
    @Select("SELECT id FROM ctr_contract WHERE deleted = 0 AND status = 'ACTIVE' "
            + "AND effective_end IS NOT NULL AND effective_end < #{today}")
    List<Long> selectExpiredIds(@Param("today") LocalDate today);

    /** 批量刷新：列出「已到期但到期日已改回将来」的合同 id，恢复为生效中 */
    @Select("SELECT id FROM ctr_contract WHERE deleted = 0 AND status = 'EXPIRED' "
            + "AND (effective_end IS NULL OR effective_end >= #{today})")
    List<Long> selectRevivedIds(@Param("today") LocalDate today);

    /**
     * 合同编号占用数。刻意不过滤 deleted：软删的行仍占着 uk_ctr_contract_no，
     * 若只查未删除行，校验会放行、插入时才撞唯一键，报错就变成 1999 而不是明确的冲突提示。
     * excludeId 传 -1 表示新增。
     */
    @Select("SELECT COUNT(1) FROM ctr_contract WHERE contract_no = #{no} AND id != #{excludeId}")
    long countByNo(@Param("no") String no, @Param("excludeId") long excludeId);

    /**
     * 合同互斥校验/反写专用：按 id 取合同但**忽略数据范围**（方法名 IgnoreScope 触发 DataScopeHandler 放行）。
     * 只看判定需要的列；冲突提示不向用户暴露他部门合同的编号。
     */
    @Select("<script>"
            + "SELECT id, contract_no, status, effective_start, effective_end FROM ctr_contract "
            + "WHERE deleted = 0 AND id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    List<CtrContract> selectByIdsIgnoreScope(@Param("ids") Collection<Long> ids);

    // ---------------------------------------------------------------- 概览 / 到期清单（S6-06）
    // 注意：别名 terminated 是 MariaDB 保留字（LOAD DATA ... TERMINATED BY），必须加反引号，
    // 否则 H2 能跑、生产 MariaDB 报 1064 语法错误（1.3.14 修复）。

    /**
     * 看板摘要：一次 SQL 聚合（不加载全表）。
     * 口径同 {@code CtrConstants.calcStatus}：已终止按 status；其余按 effective_end 与 today 比较
     * （不信任库里可能过期的 status=EXPIRED）；无到期日为长期有效不计到期档位。
     */
    @Select("SELECT COUNT(*) AS total, "
            + "COALESCE(SUM(CASE WHEN status = 'TERMINATED' THEN 1 ELSE 0 END), 0) AS `terminated`, "
            + "COALESCE(SUM(CASE WHEN status <> 'TERMINATED' AND effective_end IS NOT NULL "
            + "  AND effective_end < #{today} THEN 1 ELSE 0 END), 0) AS expired, "
            + "COALESCE(SUM(CASE WHEN status = 'TERMINATED' THEN 0 "
            + "  WHEN effective_end IS NOT NULL AND effective_end < #{today} THEN 0 ELSE 1 END), 0) AS active, "
            + "COALESCE(SUM(CASE WHEN status <> 'TERMINATED' AND effective_end IS NOT NULL "
            + "  AND effective_end >= #{today} AND effective_end <= #{d90} THEN 1 ELSE 0 END), 0) AS expiring90, "
            + "COALESCE(SUM(CASE WHEN status <> 'TERMINATED' AND effective_end IS NOT NULL "
            + "  AND effective_end >= #{today} AND effective_end <= #{d30} THEN 1 ELSE 0 END), 0) AS expiring30, "
            + "COALESCE(SUM(CASE WHEN status <> 'TERMINATED' AND effective_end IS NOT NULL "
            + "  AND effective_end >= #{today} AND effective_end <= #{d7} THEN 1 ELSE 0 END), 0) AS expiring7, "
            + "COALESCE(SUM(amount), 0) AS amount_total, "
            + "COALESCE(SUM(CASE WHEN status = 'TERMINATED' THEN 0 "
            + "  WHEN effective_end IS NOT NULL AND effective_end < #{today} THEN 0 "
            + "  ELSE COALESCE(amount, 0) END), 0) AS active_amount "
            + "FROM ctr_contract WHERE deleted = 0")
    ContractDashStat selectDashStat(@Param("today") LocalDate today,
                                    @Param("d90") LocalDate d90,
                                    @Param("d30") LocalDate d30,
                                    @Param("d7") LocalDate d7);

    /** 按合同类型统计（含全部状态，count 之和 = total） */
    @Select("SELECT contract_type AS type, COUNT(*) AS count, COALESCE(SUM(amount), 0) AS amount "
            + "FROM ctr_contract WHERE deleted = 0 GROUP BY contract_type")
    List<DashboardVo.TypeStat> selectTypeStats();

    /**
     * 即将到期清单：未终止、有到期日且落在 [today, end] 内，按到期日升序（同一天按 id 倒序），
     * 上限 limit 条（看板 Top20 / 接口最多 EXPIRING_MAX_ROWS）。
     */
    @Select("SELECT * FROM ctr_contract WHERE deleted = 0 AND status <> 'TERMINATED' "
            + "AND effective_end IS NOT NULL AND effective_end BETWEEN #{today} AND #{end} "
            + "ORDER BY effective_end ASC, id DESC LIMIT #{limit}")
    List<CtrContract> selectExpiring(@Param("today") LocalDate today,
                                     @Param("end") LocalDate end,
                                     @Param("limit") int limit);
}
