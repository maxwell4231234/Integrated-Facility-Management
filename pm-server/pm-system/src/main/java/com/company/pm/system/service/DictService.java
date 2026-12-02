package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.system.entity.SysDict;
import com.company.pm.system.mapper.SysDictMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class DictService {

    private final SysDictMapper mapper;

    public DictService(SysDictMapper mapper) {
        this.mapper = mapper;
    }

    public Map<String, List<SysDict>> all() {
        List<SysDict> list = mapper.selectList(new LambdaQueryWrapper<SysDict>()
                .orderByAsc(SysDict::getDictType).orderByAsc(SysDict::getSort));
        Map<String, List<SysDict>> grouped = new LinkedHashMap<>();
        grouped.putAll(list.stream().collect(Collectors.groupingBy(SysDict::getDictType,
                LinkedHashMap::new, Collectors.toList())));
        return grouped;
    }

    /** code -> label，供导出等后端场景使用 */
    public Map<String, String> labelMap(String type) {
        return byType(type).stream()
                .collect(Collectors.toMap(SysDict::getDictCode, SysDict::getDictLabel, (a, b) -> a));
    }

    public List<SysDict> byType(String type) {
        return mapper.selectList(new LambdaQueryWrapper<SysDict>()
                .eq(SysDict::getDictType, type).orderByAsc(SysDict::getSort));
    }
}
