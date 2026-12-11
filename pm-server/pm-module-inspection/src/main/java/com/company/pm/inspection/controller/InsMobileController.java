package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsScanVo;
import com.company.pm.inspection.service.InsMobileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 移动端专用接口。
 *
 * <p>与 `/tasks` 的区别：这里给的是「扫完这一下，我现在该干什么」，一次请求把设备、任务、
 * 模板版本、项目列表全给到，现场弱网只走一个往返。
 *
 * <p>权限用 {@code execute} 而不是 {@code view}：它是现场执行动线的入口，
 * 只读账号扫出来的东西也没法提交。
 */
@RestController("insMobileController")
@RequestMapping("/api/inspection/mobile")
public class InsMobileController {

    private final InsMobileService mobileService;

    public InsMobileController(InsMobileService mobileService) {
        this.mobileService = mobileService;
    }

    /**
     * 扫码取任务与模板（断言 9）。
     *
     * @param code 扫到的原始内容（`IFM1|A|{id}|{sig}` 或旧标签的 `eqp_no`）
     * @return 分支见 {@link InsScanVo}：TASK / DONE / NO_TASK；
     *         设备停用报废 13003、签名不符 13010
     */
    @GetMapping("/scan")
    @RequirePermission(module = InsConstants.MODULE, action = "execute")
    public R<InsScanVo> scan(@RequestParam String code) {
        return R.ok(mobileService.scan(code));
    }
}
