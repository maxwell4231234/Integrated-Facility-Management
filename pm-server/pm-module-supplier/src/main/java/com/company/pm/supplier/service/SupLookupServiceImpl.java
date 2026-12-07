package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 跨模块只读门面实现 */
@Service
public class SupLookupServiceImpl implements SupLookupService {

    private final SupSupplierMapper supplierMapper;

    public SupLookupServiceImpl(SupSupplierMapper supplierMapper) {
        this.supplierMapper = supplierMapper;
    }

    @Override
    public Map<Long, String> nameMap() {
        Map<Long, String> map = new HashMap<>();
        for (SupSupplier s : supplierMapper.selectList(new LambdaQueryWrapper<SupSupplier>()
                .select(SupSupplier::getId, SupSupplier::getName))) {
            map.put(s.getId(), s.getName());
        }
        return map;
    }

    @Override
    public List<SupOption> qualifiedOptions() {
        return supplierMapper.selectList(new LambdaQueryWrapper<SupSupplier>()
                        .eq(SupSupplier::getStatus, SupConstants.STATUS_QUALIFIED)
                        .eq(SupSupplier::getActive, 1)
                        .orderByAsc(SupSupplier::getCode))
                .stream().map(SupOption::of).collect(Collectors.toList());
    }

    @Override
    public SupOption get(Long id) {
        if (id == null) {
            return null;
        }
        SupSupplier s = supplierMapper.selectById(id);
        return s == null ? null : SupOption.of(s);
    }
}
