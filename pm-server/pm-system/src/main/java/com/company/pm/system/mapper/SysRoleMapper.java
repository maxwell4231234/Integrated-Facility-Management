package com.company.pm.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.system.entity.SysRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    /**
     * 物理删除角色。
     *
     * <p>角色不能走 {@code @TableLogic} 软删除：{@code sys_role.code} 上有唯一索引，
     * 软删除后行还在，同名角色就再也建不出来了（直接撞唯一键，报 500）。
     * 角色是配置数据，删掉即删掉，变更轨迹由 sys_audit_log 兜底。
     */
    @Delete("DELETE FROM sys_role WHERE id = #{id}")
    int hardDeleteById(@Param("id") Long id);
}
