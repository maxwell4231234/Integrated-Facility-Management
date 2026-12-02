package com.company.pm.equipment.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 位置调拨：换位置但编号不变 */
@Data
public class MoveRequest {

    @NotNull(message = "请选择新的位置")
    private Long locationId;

    @Size(max = 200, message = "位置补充说明不能超过 200 字")
    private String installPlace;

    @Size(max = 500, message = "调拨原因不能超过 500 字")
    private String reason;
}
