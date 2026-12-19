package com.company.pm.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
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
}
