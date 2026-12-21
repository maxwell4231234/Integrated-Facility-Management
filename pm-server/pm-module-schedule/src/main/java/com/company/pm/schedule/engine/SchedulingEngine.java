package com.company.pm.schedule.engine;

/**
 * 排班求解统一接口：业务层只依赖本接口，可替换为 OR-Tools CP-SAT / Timefold 等实现。
 * 当前内置实现 {@link HeuristicSchedulingEngine}（确定性启发式 + 软约束打分）。
 */
public interface SchedulingEngine {

    String name();

    SolveResult solve(SolveInput input);
}
