package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsScanVo;
import com.company.pm.inspection.service.InsMobileService;
import com.company.pm.inspection.service.InsTaskService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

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
    private final InsTaskService taskService;

    public InsMobileController(InsMobileService mobileService, InsTaskService taskService) {
        this.mobileService = mobileService;
        this.taskService = taskService;
    }

    /**
     * 我的任务（三桶）：待办 / 已完成 / 超时，一次往返。
     *
     * <p>归属：指派给我、指派给我所在的点检分组、或未认领的待执行任务。
     * 默认只看最近 7 个业务日，够现场回看，又不会把半年的历史全拉下来。
     */
    @GetMapping("/tasks")
    @RequirePermission(module = InsConstants.SUB_MOBILE, action = "execute")
    public R<Map<String, Object>> tasks(@RequestParam(required = false) String dateFrom,
                                        @RequestParam(required = false) Integer limit) {
        LocalDate from = StringUtils.hasText(dateFrom) ? LocalDate.parse(dateFrom) : null;
        return R.ok(taskService.myTasks(UserContext.require(), from, limit == null ? 50 : limit));
    }

    /**
     * 扫码取任务与模板（断言 9）。
     *
     * @param code 扫到的原始内容（`IFM1|A|{id}|{sig}` 或旧标签的 `eqp_no`）
     * @return 分支见 {@link InsScanVo}：TASK / DONE / NO_TASK；
     *         设备停用报废 13003、签名不符 13010
     */
    @GetMapping("/scan")
    @RequirePermission(module = InsConstants.SUB_MOBILE, action = "execute")
    public R<InsScanVo> scan(@RequestParam String code) {
        return R.ok(mobileService.scan(code));
    }
}
