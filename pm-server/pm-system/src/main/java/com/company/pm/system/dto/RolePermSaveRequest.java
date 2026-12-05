package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

/** 保存角色权限：全量替换，前端传的是勾选后的完整清单 */
@Data
public class RolePermSaveRequest {

    /** 形如 maintenance:view、system:audit */
    private List<String> perms;
}
