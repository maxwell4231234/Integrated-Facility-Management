package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.entity.SupSupplier;
import lombok.Data;

/** 下拉选项：跨模块引用供应商时的最小信息，避免把整条主档暴露出去 */
@Data
public class SupOption {

    private Long id;
    private String code;
    private String name;
    private String status;
    private String level;

    public static SupOption of(SupSupplier s) {
        SupOption o = new SupOption();
        o.id = s.getId();
        o.code = s.getCode();
        o.name = s.getName();
        o.status = s.getStatus();
        o.level = s.getLevel();
        return o;
    }
}
