package com.company.pm.training.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.training.dto.query.PlanStat;
import com.company.pm.training.entity.TrnAttach;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TrnAttachMapper extends BaseMapper<TrnAttach> {

    /** 每个计划挂了几个材料（课件 + 签到表 + 照片），列表一次取回。别名用下划线，原因同 TrnRecordMapper */
    @Select("""
            SELECT a.plan_id AS plan_id, COUNT(*) AS cnt
            FROM trn_attach a
            JOIN trn_plan p ON p.id = a.plan_id AND p.deleted = 0
            WHERE a.deleted = 0 AND p.year = #{year}
            GROUP BY a.plan_id
            """)
    List<PlanStat> selectPlanAttachCounts(@Param("year") int year);
}
