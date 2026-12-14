package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.StockQuery;
import com.company.pm.inventory.dto.vo.FlowVo;
import com.company.pm.inventory.dto.vo.StockVo;
import com.company.pm.inventory.service.InvStockService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/** 库存台账与流水 */
@RestController("invStockController")
@RequestMapping("/api/inventory/stocks")
public class StockController {

    private final InvStockService stockService;

    public StockController(InvStockService stockService) {
        this.stockService = stockService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_STOCKS, action = "view")
    public R<PageResult<StockVo>> page(StockQuery q) {
        return R.ok(stockService.page(q));
    }

    @GetMapping("/flows")
    @RequirePermission(module = InvConstants.SUB_STOCKS, action = "view")
    public R<PageResult<FlowVo>> flows(@RequestParam(required = false) Long materialId,
                                       @RequestParam(required = false) Long warehouseId,
                                       @RequestParam(required = false) Integer page,
                                       @RequestParam(required = false) Integer size) {
        return R.ok(stockService.flows(materialId, warehouseId, page, size));
    }

    /** 联动预留：校验某物料可用量 */
    @GetMapping("/available")
    @RequirePermission(module = InvConstants.SUB_STOCKS, action = "view")
    public R<Map<String, Object>> available(@RequestParam Long materialId,
                                            @RequestParam(required = false) BigDecimal qty) {
        return R.ok(stockService.available(materialId, qty));
    }
}
