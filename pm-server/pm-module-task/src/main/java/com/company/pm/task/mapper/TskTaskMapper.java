package com.company.pm.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.task.entity.TskTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TskTaskMapper extends BaseMapper<TskTask> {

    /** 编号查重含已逻辑删除行（D-H：任务编号不可复用）；excludeId 传 -1 表示不排除 */
    @Select("SELECT COUNT(1) FROM tsk_task WHERE task_no = #{no} AND id != #{excludeId}")
    long countByNo(@Param("no") String no, @Param("excludeId") long excludeId);
}
