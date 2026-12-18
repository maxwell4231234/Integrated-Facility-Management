package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.entity.MntReportTpl;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MntReportTplMapper extends BaseMapper<MntReportTpl> {

    /** 物理删（不走 @TableLogic）：释放 uk_report_tpl_code，删后才能重建同 sys_code */
    @Delete("DELETE FROM mnt_report_tpl WHERE id = #{id}")
    int physicalDeleteById(@Param("id") Long id);

    /** 物理清空全表（恢复内置模板前用） */
    @Delete("DELETE FROM mnt_report_tpl")
    int physicalDeleteAll();
}
