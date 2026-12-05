package com.company.pm.maintenance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.maintenance.entity.MntReportPhoto;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MntReportPhotoMapper extends BaseMapper<MntReportPhoto> {

    /** (report_id, page_no, slot_no) 有唯一键，逻辑删除会一直占位，所以按槽位物理删 */
    @Delete("DELETE FROM mnt_report_photo WHERE report_id = #{reportId} "
            + "AND page_no = #{pageNo} AND slot_no = #{slotNo}")
    int deleteBySlot(@Param("reportId") Long reportId,
                     @Param("pageNo") int pageNo,
                     @Param("slotNo") int slotNo);

    /** 删整份报告时连带清理索引行 */
    @Delete("DELETE FROM mnt_report_photo WHERE report_id = #{reportId}")
    int deleteByReport(@Param("reportId") Long reportId);
}
