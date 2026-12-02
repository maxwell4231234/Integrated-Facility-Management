package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.entity.MntWorkAttach;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface MntWorkAttachMapper extends BaseMapper<MntWorkAttach> {

    @Delete("<script>DELETE FROM mnt_work_attach WHERE work_id IN "
            + "<foreach collection='workIds' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int hardDeleteByWorkIds(@Param("workIds") List<Long> workIds);
}
