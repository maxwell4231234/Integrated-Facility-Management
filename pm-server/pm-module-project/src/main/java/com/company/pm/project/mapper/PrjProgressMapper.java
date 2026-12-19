package com.company.pm.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.project.entity.PrjProgress;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PrjProgressMapper extends BaseMapper<PrjProgress> {

    /** 删工程时一并逻辑删进度记录，保留审计与历史可追溯（照片路径随 deleted=0 释放给 GC） */
    @Update("UPDATE prj_progress SET deleted = 1 WHERE project_id = #{projectId} AND deleted = 0")
    int deleteByProject(@Param("projectId") long projectId);

    /**
     * 现场照片是否已被其他工程（未删除的进度记录）引用。
     * 同一物理文件按 MD5 内容寻址，一个文件可能被多条记录共用路径；工程归属必须唯一。
     */
    @Select("SELECT COUNT(1) FROM prj_progress WHERE deleted = 0 AND project_id <> #{projectId} "
            + "AND photo_paths IS NOT NULL AND LOCATE(#{path}, photo_paths) > 0")
    int countPhotoUsedByOthers(@Param("projectId") long projectId, @Param("path") String path);
}
