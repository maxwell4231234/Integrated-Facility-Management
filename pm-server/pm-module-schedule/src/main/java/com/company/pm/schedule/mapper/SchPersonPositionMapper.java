package com.company.pm.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.schedule.entity.SchPersonPosition;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SchPersonPositionMapper extends BaseMapper<SchPersonPosition> {

    /** 联合表无软删语义：重存时物理清理，避免唯一键 (person_id, position_id) 撞旧行 */
    @Delete("DELETE FROM sch_person_position WHERE person_id = #{personId}")
    int deleteByPerson(@Param("personId") Long personId);
}
