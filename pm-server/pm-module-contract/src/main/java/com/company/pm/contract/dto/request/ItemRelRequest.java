package com.company.pm.contract.dto.request;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ItemRelRequest {

    /** 合同关联的维保项目；空数组表示全部解除 */
    private List<Long> itemIds = new ArrayList<>();
}
