package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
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
}
