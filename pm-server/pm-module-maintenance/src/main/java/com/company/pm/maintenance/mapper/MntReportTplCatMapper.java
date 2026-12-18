package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.entity.MntReportTplCat;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MntReportTplCatMapper extends BaseMapper<MntReportTplCat> {

    /** 物理删某模板下全部类别（释放 uk_report_tpl_cat） */
    @Delete("DELETE FROM mnt_report_tpl_cat WHERE tpl_id = #{tplId}")
    int physicalDeleteByTplId(@Param("tplId") Long tplId);

    /** 物理删单条类别（模板里移除的类别再重建同 cat_code 时不被旧行占键） */
    @Delete("DELETE FROM mnt_report_tpl_cat WHERE id = #{id}")
    int physicalDeleteById(@Param("id") Long id);

    /** 物理清空全表（恢复内置模板前用） */
    @Delete("DELETE FROM mnt_report_tpl_cat")
    int physicalDeleteAll();
}
