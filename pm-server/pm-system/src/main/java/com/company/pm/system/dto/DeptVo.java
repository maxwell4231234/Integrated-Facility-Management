package com.company.pm.system.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class DeptVo {

    private Long id;
    private Long parentId;
    private String code;
    private String name;
    private String leader;
    private Integer sortNo;
    private Integer status;
    /** 本部门直属人数（不含下级部门） */
    private Long userCount;
    private List<DeptVo> children = new ArrayList<>();
}
