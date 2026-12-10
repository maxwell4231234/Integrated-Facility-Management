package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 分组保存：成员一次性提交（整体替换，不做增量 diff） */
@Data
public class InsGroupSaveRequest {

    @Size(max = 32, message = "分组编码不能超过 32 字")
    private String code;

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 100, message = "分组名称不能超过 100 字")
    private String name;

    /** 组长：离职转派时的兜底接收人；可以不填 */
    private Long leaderId;

    private Integer active;

    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;

    /** 成员用户 id 列表；传 null 表示不动成员，传空数组表示清空 */
    private List<Long> memberIds;
}
