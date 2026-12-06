package com.company.pm.maintenance.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 保存设备模板（含保养类别）。整条提交，服务端做「按代码增删改」的差量同步。
 */
@Data
public class TplSaveRequest {

    private Long id;

    @NotBlank(message = "模板代码不能为空")
    @Size(max = 32, message = "模板代码最多 32 字")
    private String sysCode;

    @NotBlank(message = "设备系统名称不能为空")
    @Size(max = 64, message = "设备系统名称最多 64 字")
    private String sysName;

    @Size(max = 32)
    private String shortName;

    /** 对应维保模块系统分类，如 HVAC / ELEVATOR / OTHER */
    @Size(max = 32)
    private String mntSystem;

    @Size(max = 64)
    private String docNo;
    @Size(max = 16)
    private String docVersion;
    @Size(max = 32)
    private String effDate;

    private Integer sortNo;
    private Integer active;

    @Valid
    private List<Cat> cats = new ArrayList<>();

    @Data
    public static class Cat {
        private Long id;

        @NotBlank(message = "类别代码不能为空")
        @Size(max = 32, message = "类别代码最多 32 字")
        private String catCode;

        @NotBlank(message = "类别名称不能为空")
        @Size(max = 64, message = "类别名称最多 64 字")
        private String catName;

        // 库里已是 TEXT（约 16K 汉字），这里只防滥用，不再是列宽副本
        @Size(max = 20000)
        private String items;

        @Size(max = 20000)
        private String materials;

        private Integer sortNo;
    }
}
