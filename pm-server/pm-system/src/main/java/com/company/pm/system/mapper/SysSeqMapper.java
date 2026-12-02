package com.company.pm.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.system.entity.SysSeq;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysSeqMapper extends BaseMapper<SysSeq> {

    /** 行锁读取，保证并发取号不重号 */
    @Select("SELECT * FROM sys_seq WHERE seq_key = #{key} FOR UPDATE")
    SysSeq selectForUpdate(@Param("key") String key);
}
