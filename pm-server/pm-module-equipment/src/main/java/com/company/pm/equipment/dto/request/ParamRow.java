package com.company.pm.equipment.dto.request;

import lombok.Data;

/** 技术参数一行 */
@Data
public class ParamRow {
    private String code;
    private String name;
    private String value;
    private String unit;
    private Integer sort;
}
