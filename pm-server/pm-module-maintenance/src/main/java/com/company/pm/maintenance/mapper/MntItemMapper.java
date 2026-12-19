package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.entity.MntItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;


@Mapper
public interface MntItemMapper extends BaseMapper<MntItem> {

    /**
     * 合同关联维保项目时的并发串行锁：对单行加锁（SELECT ... FOR UPDATE），
     * 调用方按 id 升序逐个加锁（避免交叉关联死锁），顺带校验 itemId 是否存在。
     */
    @Select("SELECT id FROM mnt_item WHERE deleted = 0 AND id = #{id} FOR UPDATE")
    Long lockOne(@Param("id") long id);
}
