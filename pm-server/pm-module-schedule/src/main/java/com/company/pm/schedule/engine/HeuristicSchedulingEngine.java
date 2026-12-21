package com.company.pm.schedule.engine;

import com.company.pm.schedule.constant.SchConstants;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * 内置排班求解器：确定性贪心 + 多轮扰动重启 + 软约束打分。
 *
 * <p>硬约束由 {@link ScheduleRuleChecker} 统一判定，任何硬约束违反都不会被选中；
 * 覆盖需求按优先级/稀缺度顺序逐个补人（人员不足先排），无可用候选人时输出可解释缺口原因。
 * 同一输入 + 同一 seed 输出一致（与 PRD 6.4 可复现要求一致）。
 */
@Component("heuristicSchedulingEngine")
public class HeuristicSchedulingEngine implements SchedulingEngine {

    private static final int ITERATIONS = 4;

    @Override
    public String name() {
        return "heuristic";
    }

    @Override
    public SolveResult solve(SolveInput input) {
        long start = System.currentTimeMillis();
        long deadline = start + Math.max(1, input.getTimeLimitSeconds()) * 1000L;
        ScheduleRuleChecker checker = new ScheduleRuleChecker(input);

        Map<Long, SolveInput.ShiftIn> shiftMap = new HashMap<>();
        for (SolveInput.ShiftIn s : input.getShifts()) {
            shiftMap.put(s.getId(), s);
        }
        Map<Long, SolveInput.PositionIn> posMap = new HashMap<>();
        for (SolveInput.PositionIn p : input.getPositions()) {
            posMap.put(p.getId(), p);
        }
        List<SolveInput.PersonIn> persons = new ArrayList<>();
        for (SolveInput.PersonIn p : input.getPersons()) {
            if (p.active()) {
                persons.add(p);
            }
        }
        persons.sort(Comparator.comparing(SolveInput.PersonIn::getId));

        // ---- 1) 合并覆盖需求（同一日期/岗位/班次取最大 minCount、合并优先级与超配） ----
        Map<String, Group> groupMap = new LinkedHashMap<>();
        for (SolveInput.CoverageIn c : input.getCoverages()) {
            SolveInput.PositionIn pos = posMap.get(c.getPositionId());
            SolveInput.ShiftIn sh = shiftMap.get(c.getShiftId());
            if (pos == null || sh == null || c.getDate() == null) {
                continue;
            }
            if (c.getDate().isBefore(input.getDateFrom()) || c.getDate().isAfter(input.getDateTo())) {
                continue;
            }
            String key = c.getDate() + "|" + c.getPositionId() + "|" + c.getShiftId();
            Group g = groupMap.get(key);
            if (g == null) {
                g = new Group();
                g.date = c.getDate();
                g.positionId = c.getPositionId();
                g.shiftId = c.getShiftId();
                g.position = pos;
                g.shift = sh;
                g.required = Math.max(0, c.getMinCount() == null ? 0 : c.getMinCount());
                g.maxCount = c.getMaxCount() == null ? 0 : c.getMaxCount();
                g.priority = c.getPriority() == null ? 0 : c.getPriority();
                g.allowOverstaff = c.isAllowOverstaff();
                groupMap.put(key, g);
            } else {
                g.required = Math.max(g.required, c.getMinCount() == null ? 0 : c.getMinCount());
                g.maxCount = Math.max(g.maxCount, c.getMaxCount() == null ? 0 : c.getMaxCount());
                g.priority = Math.max(g.priority, c.getPriority() == null ? 0 : c.getPriority());
                g.allowOverstaff = g.allowOverstaff || c.isAllowOverstaff();
            }
        }

        // ---- 2) 保留（fixed）排班抵扣覆盖需求 ----
        for (SolveInput.FixedAssignment f : input.getFixed()) {
            if (f.getDate() == null || f.getShiftId() == null || f.getPersonId() == null) {
                continue;
            }
            String key = f.getDate() + "|" + f.getPositionId() + "|" + f.getShiftId();
            Group g = groupMap.get(key);
            if (g != null) {
                g.fixedCount++;
            }
        }

        // ---- 3) 计算每组候选池与稀缺度 ----
        List<Group> groups = new ArrayList<>();
        for (Group g : groupMap.values()) {
            g.pool = new ArrayList<>();
            g.basePool = new ArrayList<>();
            for (SolveInput.PersonIn p : persons) {
                boolean holds = p.getPositionIds() != null && p.getPositionIds().contains(g.positionId);
                boolean multiBlocked = !g.position.isAllowMultiPosition()
                        && !Objects.equals(p.getPrimaryPositionId(), g.positionId);
                if (!holds || multiBlocked) {
                    continue;
                }
                g.basePool.add(p);
                boolean certOk = g.position.getQualificationId() == null
                        || p.hasValidQual(g.position.getQualificationId(), g.date);
                boolean nightOk = !g.shift.isNight() || p.isAllowNight();
                boolean leaveOk = !onLeave(input, p.getId(), g.date, g.shift);
                if (certOk && nightOk && leaveOk) {
                    g.pool.add(p);
                }
            }
            g.need = Math.max(0, g.required - g.fixedCount);
            g.poolSize = g.pool.size();
            if (g.need > 0 || g.required > 0) {
                groups.add(g);
            }
        }
        groups.sort((a, b) -> {
            int c = Integer.compare(b.priority, a.priority);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(a.poolSize, b.poolSize);
            if (c != 0) {
                return c;
            }
            c = a.date.compareTo(b.date);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(a.shift.firstStart(), b.shift.firstStart());
            if (c != 0) {
                return c;
            }
            c = Long.compare(a.positionId, b.positionId);
            if (c != 0) {
                return c;
            }
            return Long.compare(a.shiftId, b.shiftId);
        });

        // ---- 4) 多轮求解，取（缺口最少，其次软得分最高） ----
        SolveResult best = null;
        int bestMissing = Integer.MAX_VALUE;
        int iterationsRun = 0;
        for (int it = 0; it < ITERATIONS; it++) {
            if (it > 0 && System.currentTimeMillis() >= deadline) {
                break;
            }
            iterationsRun++;
            SolveResult cur = runIteration(input, checker, groups, it, deadline, start);
            int missing = cur.getUnfilled().stream().mapToInt(SolveResult.Unfilled::getMissing).sum();
            if (best == null || missing < bestMissing
                    || (missing == bestMissing && cur.getSoftScore() > best.getSoftScore())) {
                best = cur;
                bestMissing = missing;
            }
            // 无缺口且策略允许时提前收敛；仍保留至少 2 轮让软约束比较，保证确定性
            if (it >= 1 && missing == 0) {
                break;
            }
        }
        if (best == null) {
            best = new SolveResult();
        }
        int totalRequired = 0;
        int totalFixed = 0;
        for (Group g : groups) {
            totalRequired += g.required;
            totalFixed += Math.min(g.fixedCount, g.required);
        }
        int missing = best.getUnfilled().stream().mapToInt(SolveResult.Unfilled::getMissing).sum();
        int generated = best.getAssignments().size();
        String status;
        if (missing == 0) {
            status = "FEASIBLE";
        } else if (generated + totalFixed > 0) {
            status = "PARTIAL";
        } else {
            status = "INFEASIBLE";
        }
        best.setStatus(status);
        best.setElapsedMs(System.currentTimeMillis() - start);
        Map<String, Object> stats = best.getStats();
        stats.put("engine", name());
        stats.put("iterations", iterationsRun);
        stats.put("requiredUnits", totalRequired);
        stats.put("fixedCovered", totalFixed);
        stats.put("generatedUnits", generated);
        stats.put("unfilledUnits", missing);
        stats.put("poolPersons", persons.size());
        stats.put("elapsedMs", best.getElapsedMs());
        stats.put("seed", input.getSeed());
        if (best.getExplanations().isEmpty()) {
            best.getExplanations().add("全部覆盖需求已满足");
        }
        return best;
    }

    // ---------------------------------------------------------------- 单轮

    private SolveResult runIteration(SolveInput input, ScheduleRuleChecker checker, List<Group> groups,
                                     int iteration, long deadline, long start) {
        Map<Long, List<ScheduleRuleChecker.Occ>> occByPerson = new HashMap<>();
        for (SolveInput.FixedAssignment f : input.getFixed()) {
            ScheduleRuleChecker.Occ o = checker.occ(f);
            if (o != null) {
                occByPerson.computeIfAbsent(f.getPersonId(), k -> new ArrayList<>()).add(o);
            }
        }
        for (SolveInput.FixedAssignment f : input.getHistory()) {
            ScheduleRuleChecker.Occ o = checker.occ(f);
            if (o != null) {
                occByPerson.computeIfAbsent(f.getPersonId(), k -> new ArrayList<>()).add(o);
            }
        }
        Random rnd = new Random(input.getSeed() * 31L + iteration * 7919L);
        List<SolveResult.Unfilled> unfilled = new ArrayList<>();
        List<SolveInput.AssignmentOut> assignments = new ArrayList<>();
        List<Generated> generated = new ArrayList<>();
        int missingTotal = 0;

        for (Group g : groups) {
            if (g.required <= 0) {
                continue;
            }
            if (g.need <= 0) {
                continue;
            }
            if (System.currentTimeMillis() >= deadline) {
                SolveResult.Unfilled u = unfilledOf(input, g, 0, "求解超时，未完成");
                unfilled.add(u);
                missingTotal += g.need;
                continue;
            }
            int filled = 0;
            Map<String, Integer> failReasons = new LinkedHashMap<>();
            for (int unit = 0; unit < g.need; unit++) {
                SolveInput.PersonIn bestPerson = null;
                double bestScore = -Double.MAX_VALUE;
                for (SolveInput.PersonIn p : g.pool) {
                    List<ScheduleRuleChecker.Occ> occs = occByPerson.computeIfAbsent(p.getId(), k -> new ArrayList<>());
                    List<ScheduleRuleChecker.Violation> vs = checker.check(p, g.position, g.shift, g.date, occs);
                    if (ScheduleRuleChecker.hasHard(vs)) {
                        continue;
                    }
                    List<ScheduleRuleChecker.Violation> soft = ScheduleRuleChecker.softOnly(vs);
                    double score = scoreCandidate(input, p, g.position, g.shift, g.date, occs, soft, iteration, rnd);
                    if (score > bestScore + 1e-9
                            || (Math.abs(score - bestScore) <= 1e-9 && bestPerson != null
                            && p.getId() < bestPerson.getId())) {
                        bestScore = score;
                        bestPerson = p;
                    }
                }
                if (bestPerson == null) {
                    // 失败原因归类（对 basePool 逐人检查，取第一个硬约束原因）
                    if (g.basePool.isEmpty()) {
                        failReasons.merge("无具备岗位资格/资质的人员", 1, Integer::sum);
                    } else {
                        for (SolveInput.PersonIn p : g.basePool) {
                            List<ScheduleRuleChecker.Occ> occs = occByPerson.computeIfAbsent(p.getId(), k -> new ArrayList<>());
                            List<ScheduleRuleChecker.Violation> vs = checker.check(p, g.position, g.shift, g.date, occs);
                            String reason = "不满足排班规则";
                            for (ScheduleRuleChecker.Violation v : vs) {
                                if (v.isHard()) {
                                    reason = v.getLabel() + "：" + v.getMessage();
                                    break;
                                }
                            }
                            failReasons.merge(reason, 1, Integer::sum);
                        }
                    }
                    continue;
                }
                ScheduleRuleChecker.Occ occ = checker.occ(g.date, g.shift, g.positionId, bestPerson.getId());
                occByPerson.computeIfAbsent(bestPerson.getId(), k -> new ArrayList<>()).add(occ);
                SolveInput.AssignmentOut out = new SolveInput.AssignmentOut();
                out.setDate(g.date);
                out.setPositionId(g.positionId);
                out.setShiftId(g.shiftId);
                out.setPersonId(bestPerson.getId());
                out.setStartTime(g.shift.getStartTime());
                out.setEndTime(g.shift.getEndTime());
                assignments.add(out);
                generated.add(new Generated(out, occ, bestPerson, g.position, g.shift));
                filled++;
            }
            if (filled < g.need) {
                String reason = topReasons(failReasons);
                SolveResult.Unfilled u = unfilledOf(input, g, filled, reason);
                unfilled.add(u);
                missingTotal += (g.need - filled);
            }
        }

        SolveResult res = new SolveResult();
        res.setAssignments(assignments);
        res.setUnfilled(unfilled);
        res.setSeed(input.getSeed());
        res.setExplanations(new ArrayList<>(explanations(unfilled, input)));
        res.setStats(new LinkedHashMap<>());
        ScoreDetail sd = scoreSolution(input, checker, occByPerson, generated);
        res.setSoftScore(sd.score);
        res.setSoftDetail(sd.detail);
        return res;
    }

    private SolveResult.Unfilled unfilledOf(SolveInput input, Group g, int filled, String reason) {
        SolveResult.Unfilled u = new SolveResult.Unfilled();
        u.setDate(g.date);
        u.setPositionId(g.positionId);
        u.setPositionName(g.position.getName());
        u.setShiftId(g.shiftId);
        u.setShiftName(g.shift.getName());
        u.setStart(g.shift.getStartTime());
        u.setEnd(g.shift.getEndTime());
        u.setRequired(g.required);
        u.setGot(g.fixedCount + filled);
        u.setMissing(g.need - filled);
        u.setReason(reason == null || reason.isBlank() ? "无可用候选人" : reason);
        return u;
    }

    private String topReasons(Map<String, Integer> failReasons) {
        if (failReasons.isEmpty()) {
            return "无可用候选人";
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(failReasons.entrySet());
        entries.sort((a, b) -> {
            int c = Integer.compare(b.getValue(), a.getValue());
            return c != 0 ? c : a.getKey().compareTo(b.getKey());
        });
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Map.Entry<String, Integer> e : entries) {
            if (n > 0) {
                sb.append("；");
            }
            sb.append(e.getValue()).append(" 人 ").append(e.getKey());
            if (++n >= 3) {
                break;
            }
        }
        return sb.toString();
    }

    private List<String> explanations(List<SolveResult.Unfilled> unfilled, SolveInput input) {
        List<String> list = new ArrayList<>();
        for (SolveResult.Unfilled u : unfilled) {
            list.add(String.format("%02d-%02d %s %s 缺 %d 人：%s",
                    u.getDate().getMonthValue(), u.getDate().getDayOfMonth(),
                    u.getPositionName(), u.getShiftName(), u.getMissing(), u.getReason()));
        }
        return list;
    }

    private boolean onLeave(SolveInput input, Long personId, LocalDate date, SolveInput.ShiftIn shift) {
        for (SolveInput.LeaveIn lv : input.getLeaves()) {
            if (Objects.equals(lv.getPersonId(), personId) && lv.covers(date, shift.intervals())) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- 打分

    private double scoreCandidate(SolveInput input, SolveInput.PersonIn p, SolveInput.PositionIn pos,
                                  SolveInput.ShiftIn shift, LocalDate date, List<ScheduleRuleChecker.Occ> occs,
                                  List<ScheduleRuleChecker.Violation> soft, int iteration, Random rnd) {
        double score = 0;
        for (ScheduleRuleChecker.Violation v : soft) {
            score -= 3.0;
        }
        int wFair = input.getWeightFairness();
        int wPref = input.getWeightPreference();
        int wCont = input.getWeightContinuity();
        int wOt = input.getWeightOvertime();
        int wNight = input.getWeightNightRest();
        String strategy = input.getStrategy() == null ? "BALANCE" : input.getStrategy();
        double fairMul = 1.0;
        double prefMul = 1.0;
        double contMul = 1.0;
        switch (strategy) {
            case "FAIR":
                fairMul = 1.8;
                break;
            case "COMPACT":
                contMul = 2.0;
                fairMul = 0.5;
                break;
            case "PRESERVE":
                prefMul = 1.6;
                contMul = 1.4;
                break;
            default:
                fairMul = 1.3;
                break;
        }
        // 偏好班次
        if (p.getPreferredShiftId() != null && Objects.equals(p.getPreferredShiftId(), shift.getId())) {
            score += wPref * 2.0 * prefMul;
        }
        // 公平：已排工时/夜班/节假日越少越优先
        double totalHours = 0;
        int nightCount = 0;
        int holidayCount = 0;
        int weekHours = 0;
        LocalDate prev = date.minusDays(1);
        LocalDate next = date.plusDays(1);
        int weekKey = SolveInput.isoWeekKey(date);
        boolean prevSame = false;
        boolean prevDiff = false;
        boolean nextSame = false;
        boolean prevNight = false;
        for (ScheduleRuleChecker.Occ o : occs) {
            double h = o.getShift().getDurationHours() > 0 ? o.getShift().getDurationHours() : 8;
            totalHours += h;
            if (o.getShift().isNight()) {
                nightCount++;
            }
            if (!"WORKDAY".equals(input.dayType(o.getDate()))) {
                holidayCount++;
            }
            if (SolveInput.isoWeekKey(o.getDate()) == weekKey) {
                weekHours += (int) Math.round(h);
            }
            if (prev.equals(o.getDate())) {
                if (Objects.equals(o.getShift().getId(), shift.getId())) {
                    prevSame = true;
                } else {
                    prevDiff = true;
                }
            }
            if (next.equals(o.getDate()) && Objects.equals(o.getShift().getId(), shift.getId())) {
                nextSame = true;
            }
            if (o.getShift().isNight() && date.minusDays(1).equals(o.getDate())) {
                prevNight = true;
            }
        }
        score -= wFair * fairMul * (totalHours * 0.15 + nightCount * 0.6 + holidayCount * 0.8);
        if (prevSame) {
            score += wCont * 2.0 * contMul;
        } else if (prevDiff) {
            score -= wCont * 0.5;
        }
        if (nextSame) {
            score += wCont * 0.8 * contMul;
        }
        // 加班临近上限惩罚
        EffectiveRule r = input.ruleFor(p.getId(), pos.getId());
        if (r == null) {
            r = input.getDefaultRule();
        }
        int maxWH = r.getMaxWeeklyHours() == null ? 0 : r.getMaxWeeklyHours();
        if (maxWH > 0) {
            double dur = shift.getDurationHours() > 0 ? shift.getDurationHours() : 8;
            if (weekHours + dur > maxWH * 0.8) {
                score -= wOt * 1.5;
            }
        }
        // 夜班后次日排班（软规则时尽量不排）
        if (prevNight) {
            score -= wNight * 2.0;
        }
        // 扰动：第 0 轮不扰动（稳定基准），后续轮引入轻微随机探索
        if (iteration > 0) {
            score += (rnd.nextDouble() - 0.5) * 1.2;
        }
        return score;
    }

    private ScoreDetail scoreSolution(SolveInput input, ScheduleRuleChecker checker,
                                      Map<Long, List<ScheduleRuleChecker.Occ>> occByPerson,
                                      List<Generated> generated) {
        int softViolations = 0;
        int prefMatches = 0;
        int prefConfigured = 0;
        int nightShifts = 0;
        int holidayShifts = 0;
        int overtimeWeeks = 0;
        for (Generated g : generated) {
            if (g.person.getPreferredShiftId() != null) {
                prefConfigured++;
                if (Objects.equals(g.person.getPreferredShiftId(), g.shift.getId())) {
                    prefMatches++;
                }
            }
            if (g.shift.isNight()) {
                nightShifts++;
            }
            if (!"WORKDAY".equals(input.dayType(g.out.getDate()))) {
                holidayShifts++;
            }
            List<ScheduleRuleChecker.Occ> all = occByPerson.getOrDefault(g.person.getId(), List.of());
            List<ScheduleRuleChecker.Occ> others = new ArrayList<>();
            for (ScheduleRuleChecker.Occ o : all) {
                if (o != g.occ) {
                    others.add(o);
                }
            }
            List<ScheduleRuleChecker.Violation> vs = checker.check(g.person, g.position, g.shift, g.out.getDate(), others);
            softViolations += ScheduleRuleChecker.softOnly(vs).size();
        }
        // 公平度：在职人员总工时标准差
        double sum = 0;
        double sumSq = 0;
        int n = 0;
        for (SolveInput.PersonIn p : input.getPersons()) {
            if (!p.active()) {
                continue;
            }
            double h = 0;
            for (ScheduleRuleChecker.Occ o : occByPerson.getOrDefault(p.getId(), List.of())) {
                if (!o.getDate().isBefore(input.getDateFrom()) && !o.getDate().isAfter(input.getDateTo())) {
                    h += o.getShift().getDurationHours() > 0 ? o.getShift().getDurationHours() : 8;
                }
            }
            sum += h;
            sumSq += h * h;
            n++;
        }
        double avg = n == 0 ? 0 : sum / n;
        double std = n == 0 ? 0 : Math.sqrt(Math.max(0, sumSq / n - avg * avg));
        double prefMissRatio = prefConfigured == 0 ? 0 : 1.0 - (double) prefMatches / prefConfigured;
        int penalty = softViolations * 5 + (int) Math.round(std * 3.0) + (int) Math.round(prefMissRatio * 10.0);
        int score = Math.max(0, Math.min(100, 100 - penalty));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("softViolations", softViolations);
        detail.put("preferenceMatches", prefMatches);
        detail.put("preferredAssignments", prefConfigured);
        detail.put("fairnessStdDevHours", Math.round(std * 100) / 100.0);
        detail.put("avgHours", Math.round(avg * 100) / 100.0);
        detail.put("nightShifts", nightShifts);
        detail.put("holidayShifts", holidayShifts);
        detail.put("assignments", generated.size());
        detail.put("penalty", penalty);
        ScoreDetail sd = new ScoreDetail();
        sd.score = score;
        sd.detail = detail;
        return sd;
    }

    // ---------------------------------------------------------------- 内部类

    private static class ScoreDetail {
        int score;
        Map<String, Object> detail;
    }

    private static class Generated {
        final SolveInput.AssignmentOut out;
        final ScheduleRuleChecker.Occ occ;
        final SolveInput.PersonIn person;
        final SolveInput.PositionIn position;
        final SolveInput.ShiftIn shift;

        Generated(SolveInput.AssignmentOut out, ScheduleRuleChecker.Occ occ, SolveInput.PersonIn person,
                  SolveInput.PositionIn position, SolveInput.ShiftIn shift) {
            this.out = out;
            this.occ = occ;
            this.person = person;
            this.position = position;
            this.shift = shift;
        }
    }

    private static class Group {
        LocalDate date;
        Long positionId;
        Long shiftId;
        SolveInput.PositionIn position;
        SolveInput.ShiftIn shift;
        int required;
        int maxCount;
        int priority;
        boolean allowOverstaff;
        int fixedCount;
        int need;
        int poolSize;
        List<SolveInput.PersonIn> pool = new ArrayList<>();
        List<SolveInput.PersonIn> basePool = new ArrayList<>();
    }
}
