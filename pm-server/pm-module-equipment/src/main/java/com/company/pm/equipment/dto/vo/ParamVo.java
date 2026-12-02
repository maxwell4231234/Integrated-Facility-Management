package com.company.pm.equipment.dto.vo;

import lombok.Data;

@Data
public class ParamVo {
    private Long id;
    private String code;
    private String name;
    private String value;
    private String unit;
    private Integer sort;
}
