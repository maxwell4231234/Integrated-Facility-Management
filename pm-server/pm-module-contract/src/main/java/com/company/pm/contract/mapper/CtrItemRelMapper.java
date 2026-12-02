package com.company.pm.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.contract.entity.CtrItemRel;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CtrItemRelMapper extends BaseMapper<CtrItemRel> {

    /** 合同整单重挂关联：必须物理删除，否则逻辑删除行会撞 (contract_id, item_id) 唯一键 */
    @Delete("DELETE FROM ctr_item_rel WHERE contract_id = #{contractId}")
    int deleteByContract(@Param("contractId") long contractId);
}
