package com.company.pm.equipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 新增 / 编辑设备。eqpNo 留空则按「系统缩写-位置简码-流水」自动生成。
 */
@Data
public class AssetSaveRequest {

    private Long id;

    @Size(max = 64, message = "设备编号不能超过 64 字")
    private String eqpNo;

    @Size(max = 64, message = "资产编号不能超过 64 字")
    private String assetNo;

    @NotBlank(message = "设备名称不能为空")
    @Size(max = 200, message = "设备名称不能超过 200 字")
    private String name;

    /** 分类必填：决定系统、参数模板与编号缩写 */
    private Long categoryId;

    private String system;

    private Long locationId;

    @Size(max = 200, message = "位置补充说明不能超过 200 字")
    private String installPlace;

    @Size(max = 64, message = "品牌不能超过 64 字")
    private String brand;
    @Size(max = 100, message = "规格型号不能超过 100 字")
    private String model;
    @Size(max = 64, message = "出厂编号不能超过 64 字")
    private String serialNo;
    @Size(max = 32, message = "功率/容量不能超过 32 字")
    private String power;
    @Size(max = 200, message = "规格摘要不能超过 200 字")
    private String spec;

    @Size(max = 64, message = "责任人不能超过 64 字")
    private String keeper;
    /** 责任人用户 id（点检派单用）；留空表示只填了姓名，点检生成任务时按姓名唯一匹配 */
    private Long keeperId;
    @Size(max = 100, message = "供应商不能超过 100 字")
    private String vendor;
    private Long contractId;

    private LocalDate installDate;
    private LocalDate acceptDate;
    private LocalDate warrantyEnd;
    private Integer designLife;

    private String status;
    private String critical;
    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;

    /** 技术参数；传了就整体覆盖，不传表示不动 */
    private List<ParamRow> params;

    /** 状态变更 / 位置变化时的原因，非空会写进履历 */
    @Size(max = 500, message = "变更原因不能超过 500 字")
    private String reason;
}
