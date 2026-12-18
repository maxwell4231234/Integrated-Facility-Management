package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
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

import java.util.LinkedHashMap;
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
    @RequirePermission(module = MntConstants.SUB_SCHEDULE, action = "view")
    public R<MatrixVo> matrix(@RequestParam(required = false) Integer year,
                              @RequestParam(required = false) String system,
                              @RequestParam(required = false) String mode,
                              @RequestParam(required = false) Integer active,
                              @RequestParam(required = false) String keyword) {
        return R.ok(workService.matrix(year, system, mode, active, keyword));
    }

    /** 点格改周期（不能用来清空格：清空走 /cell/clear，需管理密码） */
    @PostMapping("/cell")
    @RequirePermission(module = MntConstants.SUB_SCHEDULE, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "update_cell", target = "mnt_work")
    public R<Map<String, Object>> updateCell(@Valid @RequestBody CellUpdateRequest req) {
        MntScheduleService.SlotWriteResult res = workService.updateCell(req.getYear(), req.getItemId(), req.getMonth(),
                req.getCode(), req.getCodes(), req.getSyncItemCycle());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("works", res.getWorks());
        out.put("kept", res.getKept());
        out.put("dropped", res.getDropped());
        out.put("month", req.getMonth());
        return R.ok(out);
    }

    /** 清空某月排程：只清空白未开始的 PENDING，DONE 与已登记作业保留；需管理密码 */
    @PostMapping("/cell/clear")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_SCHEDULE, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "clear_cell", target = "mnt_work")
    public R<Map<String, Object>> clearCell(@Valid @RequestBody CellUpdateRequest req) {
        MntScheduleService.SlotWriteResult res = workService.clearCell(req.getYear(), req.getItemId(), req.getMonth());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("works", 0);
        out.put("kept", res.getKept());
        out.put("dropped", res.getDropped());
        out.put("month", req.getMonth());
        return R.ok(out);
    }

    /** 一键重算排程：不传 itemIds 表示全部启用项目 */
    @PostMapping("/auto")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_SCHEDULE, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "auto_schedule", target = "mnt_work")
    public R<Map<String, Object>> auto(@Valid @RequestBody AutoScheduleRequest req) {
        List<MntItem> items;
        if (req.getItemIds() != null && !req.getItemIds().isEmpty()) {
            if (req.getItemIds().size() > 2000) {
                throw BizException.param("单次重排项目数上限为 2000");
            }
            items = itemMapper.selectBatchIds(req.getItemIds());
            if (items.isEmpty()) {
                throw BizException.param("未找到指定项目");
            }
        } else {
            items = itemMapper.selectList(new LambdaQueryWrapper<MntItem>().eq(MntItem::getActive, 1));
        }
        if (items.size() > 2000) {
            throw BizException.param("单次重排项目数上限为 2000");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(
                Map.of("year", req.getYear(), "items", items.size()), 4000));

        // 指定单个项目时可在重算前顺手改周期/起始月/基准日（项目设置单独落库；作业重算在 autoScheduleAll 事务内整批提交/回滚）
        if (req.getItemIds() != null && items.size() == 1
                && (req.getCycle() != null || req.getStartMonth() != null || req.getAnchorDay() != null)) {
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

        int total = scheduleService.autoScheduleAll(items, req.getYear());
        AuditContext.setAfter(JsonUtils.toJsonQuietly(
                Map.of("year", req.getYear(), "items", items.size(), "works", total), 4000));
        return R.ok(Map.of("items", items.size(), "works", total, "year", req.getYear()));
    }
}
