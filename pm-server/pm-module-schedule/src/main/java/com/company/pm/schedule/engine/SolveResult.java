package com.company.pm.schedule.engine;

import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 求解输出（对应 PRD 6.3/6.4）。 */
@Data
public class SolveResult {

    /** FEASIBLE / PARTIAL / INFEASIBLE */
    private String status;
    private List<SolveInput.AssignmentOut> assignments = new ArrayList<>();
    private List<Unfilled> unfilled = new ArrayList<>();
    private int softScore;
    private Map<String, Object> softDetail = new LinkedHashMap<>();
    private List<String> explanations = new ArrayList<>();
    private Map<String, Object> stats = new LinkedHashMap<>();
    private long elapsedMs;
    private long seed;

    @Data
    public static class Unfilled {
        private LocalDate date;
        private Long positionId;
        private String positionName;
        private Long shiftId;
        private String shiftName;
        private String start;
        private String end;
        private int required;
        private int got;
        private int missing;
        private String reason;
    }
}
