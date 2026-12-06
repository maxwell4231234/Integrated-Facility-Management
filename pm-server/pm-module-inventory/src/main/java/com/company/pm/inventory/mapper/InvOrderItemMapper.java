package com.company.pm.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.inventory.entity.InvOrderItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InvOrderItemMapper extends BaseMapper<InvOrderItem> {
}
