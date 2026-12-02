package com.company.pm.training.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.training.entity.TrnPlanStatus;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 计划 × 月份的人工状态覆盖表。
 *
 * <p>注意：这张表有 {@code UNIQUE (plan_id, month)} 约束，而 {@code BaseEntity.deleted}
 * 是逻辑删除位——软删的行仍然占着唯一键，之后同一个月再设置状态就会撞键。
 * 所以「恢复自动」走 {@link #hardDelete}（物理删），读取走 {@link #findOneRaw}
 * （连软删行一起捞，兼容历史残留），写回走 {@link #reviveAndUpdate}（顺手把 deleted 归零）。
 */
@Mapper
public interface TrnPlanStatusMapper extends BaseMapper<TrnPlanStatus> {

    /**
     * 取某年度全部计划的手工状态。
     * 一次性捞出来在内存里按 (planId, month) 建索引，避免矩阵渲染时 N×12 次查询。
     */
    @Select("""
            SELECT s.* FROM trn_plan_status s
              JOIN trn_plan p ON p.id = s.plan_id
             WHERE p.year = #{year} AND p.deleted = 0 AND s.deleted = 0
            """)
    List<TrnPlanStatus> listByYear(@Param("year") Integer year);

    /** 按计划 + 月份取一条，**包含**已被逻辑删除的行 */
    @Select("""
            SELECT * FROM trn_plan_status
             WHERE plan_id = #{planId} AND month = #{month}
             LIMIT 1
            """)
    TrnPlanStatus findOneRaw(@Param("planId") Long planId, @Param("month") Integer month);

    /** 已存在（含软删残留）时直接改值并复活，绕开逻辑删除位 */
    @Update("""
            UPDATE trn_plan_status
               SET status = #{status},
                   remark = #{remark},
                   deleted = 0,
                   updated_by = #{userId},
                   updated_at = CURRENT_TIMESTAMP
             WHERE plan_id = #{planId} AND month = #{month}
            """)
    int reviveAndUpdate(@Param("planId") Long planId,
                        @Param("month") Integer month,
                        @Param("status") String status,
                        @Param("remark") String remark,
                        @Param("userId") Long userId);

    /** 物理删除，把唯一键让出来 */
    @Delete("DELETE FROM trn_plan_status WHERE plan_id = #{planId} AND month = #{month}")
    int hardDelete(@Param("planId") Long planId, @Param("month") Integer month);
}
