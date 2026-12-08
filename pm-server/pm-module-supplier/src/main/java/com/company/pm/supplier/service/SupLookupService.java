package com.company.pm.supplier.service;

import com.company.pm.supplier.dto.vo.SupOption;

import java.util.Collection;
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

    /** 指定 id 集合的名称，避免列表页为了几十个名字把整表拉一遍 */
    Map<Long, String> nameMapOf(Collection<Long> ids);

    /** 指定 id 集合的选项（带编码/状态），合同/单据列表要展示「编码+名称」时用 */
    Map<Long, SupOption> optionMapOf(Collection<Long> ids);

    /** 主档总数（含各状态、不含已删除），概览统计用 */
    long countAll();

    /** 可用于新合同/新单据的供应商：status=QUALIFIED 且 active=1 */
    List<SupOption> qualifiedOptions();

    /** 单条，不存在返回 null */
    SupOption get(Long id);
}
