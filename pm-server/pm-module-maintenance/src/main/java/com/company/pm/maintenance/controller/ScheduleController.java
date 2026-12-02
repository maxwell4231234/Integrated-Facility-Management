package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.request.AutoScheduleRequest;
import com.company.pm.maintenance.dto.request.CellUpdateRequest;
import com.company.pm.maintenance.dto.vo.MatrixVo;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.mapper.MntItemMapper;
import com.company.pm.maintenance.service.MntScheduleService;
import com.company.pm.maintenance.service.MntWorkService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 年度矩阵与排程维护。
 */
@RestController
@RequestMapping("/api/maintenance/schedule")
public class ScheduleController {

    private final MntWorkService workService;
    private final MntScheduleService scheduleService;
    private final MntItemMapper itemMapper;

    public ScheduleController(MntWorkService workService, MntScheduleService scheduleService,
                              MntItemMapper itemMapper) {
        this.workService = workService;
        this.scheduleService = scheduleService;
        this.itemMapper = itemMapper;
    }

    /** 年度矩阵：项目 × 12 月 */
    @GetMapping("/matrix")
    @RequirePermission(module = MntConstants.MODULE, action = "view")
    public R<MatrixVo> matrix(@RequestParam(required = false) Integer year,
                              @RequestParam(required = false) String system,
                              @RequestParam(required = false) String mode,
                              @RequestParam(required = false) Integer active,
                              @RequestParam(required = false) String keyword) {
        return R.ok(workService.matrix(year, system, mode, active, keyword));
    }

    /** 点格改周期：code 传空即该月不排 */
    @PostMapping("/cell")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.MODULE, action = "manage")
    @AuditLog(module = MntConstants.MODULE, action = "update_cell", target = "mnt_work")
    public R<Map<String, Object>> updateCell(@Valid @RequestBody CellUpdateRequest req) {
        int n = workService.updateCell(req.getYear(), req.getItemId(), req.getMonth(),
                req.getCode(), req.getCodes(), req.getSyncItemCycle());
        return R.ok(Map.of("works", n, "month", req.getMonth()));
    }

    /** 一键重算排程：不传 itemIds 表示全部启用项目 */
    @PostMapping("/auto")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.MODULE, action = "manage")
    @AuditLog(module = MntConstants.MODULE, action = "auto_schedule", target = "mnt_work")
    public R<Map<String, Object>> auto(@Valid @RequestBody AutoScheduleRequest req) {
        List<MntItem> items;
        if (req.getItemIds() != null && !req.getItemIds().isEmpty()) {
            items = itemMapper.selectBatchIds(req.getItemIds());
            if (items.isEmpty()) {
                throw BizException.param("未找到指定项目");
            }
            if (items.size() == 1 && (req.getCycle() != null || req.getStartMonth() != null
                    || req.getAnchorDay() != null)) {
                MntItem it = items.get(0);
                if (MntConstants.isCycle(req.getCycle())) {
                    it.setCycle(req.getCycle());
                }
                if (req.getStartMonth() != null) {
                    it.setStartMonth(MntScheduleService.clampStartMonth(req.getStartMonth()));
                }
                if (req.getAnchorDay() != null) {
                    it.setAnchorDay(MntScheduleService.clampAnchor(req.getAnchorDay()));
                }
                itemMapper.updateById(it);
            }
        } else {
            items = itemMapper.selectList(new LambdaQueryWrapper<MntItem>().eq(MntItem::getActive, 1));
        }
        int total = 0;
        for (MntItem it : items) {
            total += scheduleService.writeDates(it.getId(), req.getYear(), it.getCycle(),
                    it.getStartMonth(), it.getAnchorDay());
        }
        return R.ok(Map.of("items", items.size(), "works", total, "year", req.getYear()));
    }
}
