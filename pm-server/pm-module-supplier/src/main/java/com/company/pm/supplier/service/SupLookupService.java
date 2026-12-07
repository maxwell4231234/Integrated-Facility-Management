package com.company.pm.supplier.service;

import com.company.pm.supplier.dto.vo.SupOption;

import java.util.List;
import java.util.Map;

/**
 * 跨模块只读门面。合同（选乙方）、仓库（单据供应商）只注入本接口，
 * 不直接访问 SupSupplierMapper，保证读写边界清晰。
 *
 * 约定：本接口只读，任何写操作必须回 supplier 模块自己的接口。
 */
public interface SupLookupService {

    /** id -> 名称。含全部状态，用于历史单据/合同展示名称 */
    Map<Long, String> nameMap();

    /** 可用于新合同/新单据的供应商：status=QUALIFIED 且 active=1 */
    List<SupOption> qualifiedOptions();

    /** 单条，不存在返回 null */
    SupOption get(Long id);
}
