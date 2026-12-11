package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import lombok.Data;

/**
 * 扫码结果（`/mobile/scan`）。
 *
 * <p>一次扫码要把「设备 + 该做哪条任务 + 用哪个模板版本 + 每项怎么填」全给到移动端，
 * 因为现场是弱网环境，多一次往返就多一次卡住的机会。
 *
 * <p>分支（{@link #branch}）：
 * <ul>
 *   <li>{@code TASK}：有可执行任务 → 直接进执行页；{@code claimable=false} 表示被他人占着，
 *       界面提示姓名并引导走转派，而不是让点检员白填一遍再被 13005 拒</li>
 *   <li>{@code DONE}：今日已完成 → {@code recordId} 指向那条记录，客户端跳结果页，不重复建单</li>
 *   <li>{@code NO_TASK}：今日无任务 → 返回设备 + 当前生效模板，客户端按「临时点检」建 MANUAL</li>
 * </ul>
 *
 * <p>设备停用/报废在服务端就报 {@code 13003}、签名不符报 {@code 13010}，两者都不返回模板 ——
 * 让人先填完一堆再被拒是最浪费现场时间的行为。
 */
@Data
public class InsScanVo {

    // ---------------------------------------------------------------- 设备

    private Long assetId;
    private String eqpNo;
    private String name;
    private String status;
    private String statusLabel;
    private String categoryName;
    private String locationName;
    /** 标签来源：SIGNED（签名标签）/ EQP_NO（旧标签按编号）/ ID */
    private String via;

    // ---------------------------------------------------------------- 分支

    /** TASK / DONE / NO_TASK */
    private String branch;
    private String branchLabel;
    /** 可以直接在原界面上手做的下一步说明 */
    private String hint;

    // ---------------------------------------------------------------- 任务

    private InsTaskVo task;
    /** branch=DONE 时的记录 id */
    private Long recordId;
    /** false 表示任务已被他人认领（仍是 PENDING，可走转派） */
    private Boolean claimable;
    /** 占用者姓名；claimable=false 时给界面提示 */
    private String occupiedByName;

    // ---------------------------------------------------------------- 模板

    private InsTplBundleVo template;

    public void setBranch(String branch) {
        this.branch = branch;
        this.branchLabel = InsConstants.scanBranchLabel(branch);
    }
}
