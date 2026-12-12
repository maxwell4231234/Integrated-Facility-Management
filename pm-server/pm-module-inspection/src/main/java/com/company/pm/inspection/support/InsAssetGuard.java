package com.company.pm.inspection.support;

import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.common.exception.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 设备可用性的「二次校验」：执行、提交前再查一次台账。
 *
 * <p>为什么不能只靠每日 00:20 的 {@code device-sweep}：设备下午报废，已经派出去的任务要等到
 * 次日才会被作废，中间这段时间现场照样能扫码、能提交 —— 记录挂在一台报废设备上，
 * 后面几张报表的设备维度全歪。所以在这两个动作前各查一次：
 * <ul>
 *   <li>{@code InsTaskService.start} —— 开始执行时</li>
 *   <li>{@code InsRecordService.submit} —— 提交时</li>
 * </ul>
 *
 * <p>口径与扫码一致（{@code InsQrService.AssetRow.usable()}）：{@code deleted=0} + {@code active=1} +
 * {@code status=IN_USE}。也就是说<b>「维修中」也算不可用</b> —— 一台正在拆的机组让人去点检，
 * 得出的数据没有意义。
 *
 * <p>错误码统一 {@link InsConstants#ERR_TARGET_INACTIVE}（13003），与扫码、建计划时的提示同一个码。
 */
@Component
public class InsAssetGuard {

    private final JdbcTemplate jdbcTemplate;

    public InsAssetGuard(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 台账行（只取校验要用的字段） */
    public record Asset(Long id, String name, String status, int active) {

        /** 与扫码口径一致：在用且启用才算可用 */
        public boolean usable() {
            return active == 1 && EqpConstants.STATUS_IN_USE.equals(status);
        }
    }

    /**
     * 设备必须可用，否则 13003。
     *
     * @param assetId 设备 id；任务目标是分类时调用方自己跳过
     * @param action  动作名，拼进提示语（如「提交点检记录」）
     */
    public void requireUsable(Long assetId, String action) {
        Asset a = of(assetId);
        if (a == null) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备不存在或已删除，不能" + action);
        }
        if (!a.usable()) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备「" + a.name() + "」已" + EqpConstants.statusLabel(a.status()) + "，不能" + action);
        }
    }

    /** 查台账；不存在（含软删除）返回 null */
    public Asset of(Long assetId) {
        if (assetId == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, status, active FROM eqp_asset WHERE deleted = 0 AND id = ?", assetId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> r = rows.get(0);
        return new Asset(
                ((Number) r.get("id")).longValue(),
                (String) r.get("name"),
                (String) r.get("status"),
                r.get("active") == null ? 0 : ((Number) r.get("active")).intValue());
    }
}
