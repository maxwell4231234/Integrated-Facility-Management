package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchShift;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchShiftMapper extends BaseMapper<SchShift> {

    /** 物理删除：name 有唯一索引，逻辑删除的旧行会让同名班次再也建不出来 */
    @Delete("DELETE FROM sch_shift WHERE id = #{id}")
    int deletePhysical(@Param("id") long id);
}
