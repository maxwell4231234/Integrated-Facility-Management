package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class PostVo {

    private Long id;
    private String name;
    private Integer requiredCount;
    private Integer schedulable;
    private String schedulableLabel;
    private Integer sortNo;
    private Integer active;
    private String remark;

    /** 该岗位在职人数 */
    private Integer staffCount;

    // ---------------------------------------------------------------- 休息规则
    private String ruleType;
    private String ruleTypeLabel;
    /** 中文摘要，如「上 2 休 1」「月休 4 天」「周六周日休」 */
    private String ruleLabel;
    private Integer cycleWork;
    private Integer cycleRest;
    private Integer monthRest;
    private String restWeekdays;
    /** 按规则换算的每人每月应休天数 */
    private Integer monthRestDays;

    // ---------------------------------------------------------------- 需求
    /** 需求人数：班次 × 星期，前端直接渲染成 7 列的小表格 */
    private List<DemandRowVo> demands = new ArrayList<>();
    /** 整岗每天需要的人次（7 项，索引 0=周一） */
    private List<Integer> demandByWeekday = new ArrayList<>();
    /** 整岗每月的需求人天（Σ 每天人次） */
    private Integer monthNeedPersonDays;
    /** 按「编制人数 × 可出勤天数」估算的每月可出人天 */
    private Integer monthCapacityPersonDays;
    /** 人手是否够：capacity - need，负数表示缺 */
    private Integer balancePersonDays;

    @Data
    public static class DemandRowVo {
        private Long shiftId;
        private String shiftName;
        private String shortName;
        private String color;
        private String timeLabel;
        /** 班次是否启用：停用班次的需求仍回显保留，避免编辑保存时被清掉 */
        private Integer active;
        /** 7 项，索引 0=周一 … 6=周日 */
        private List<Integer> counts = new ArrayList<>();
        private Integer total;
    }

    /** 便于前端按星期取值的辅助结构（weekday → 需要人数） */
    private Map<Integer, Integer> demandMap = new LinkedHashMap<>();
}
