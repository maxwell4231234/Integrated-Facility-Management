package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchDemand;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchDemandMapper extends BaseMapper<SchDemand> {

    /** 保存岗位需求时整岗重配：物理删除，避免逻辑删除的旧行撞 (post_id, shift_id, weekday) 唯一键 */
    @Delete("DELETE FROM sch_demand WHERE post_id = #{postId}")
    int deleteByPost(@Param("postId") long postId);

    /** 删除班次时同步清掉该班次的需求行，避免留下孤儿需求 */
    @Delete("DELETE FROM sch_demand WHERE shift_id = #{shiftId}")
    int deleteByShift(@Param("shiftId") long shiftId);
}
