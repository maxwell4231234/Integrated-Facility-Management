package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.request.ImportCommitRequest;
import com.company.pm.maintenance.dto.vo.ImportPreviewVo;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.excel.SheetReader;
import com.company.pm.maintenance.mapper.MntItemMapper;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Excel 导入向导：解析 → 校验/冲突识别 → 预览 → 提交。
 *
 * 现场表格不规整，识别规则刻意做宽松：
 *  · 不要求固定列号，靠表头中文关键字定位（表头可能在第 4 行）
 *  · 月份列靠「1月…12月」表头定位
 *  · 格内允许「月○」「季○」「年○」「半月×2○」这类写法
 *
 * 冲突识别针对「周期写季度，却把 2 月也标上了」这种下拉填充带出来的幽灵月份：
 * 锚点优先取该项目自己标成本周期代码的月份，没有才退回标准落月。
 */
@Service
public class MntImportService {

    private static final Logger log = LoggerFactory.getLogger(MntImportService.class);
    private static final Pattern MONTH_HEADER = Pattern.compile("^\\s*(\\d{1,2})\\s*月");
    private static final int MAX_SCAN_ROW = 25;
    private static final long TOKEN_TTL_MS = 30 * 60 * 1000L;
    /** 预览缓存容量上限：超限先逐出最旧，避免反复预览把内存吃满 */
    private static final int MAX_CACHE = 200;

    private final MntItemMapper itemMapper;
    private final MntScheduleService scheduleService;

    /** 预览结果暂存：token → 解析结果，30 分钟过期，仅发起人可用 */
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public MntImportService(MntItemMapper itemMapper, MntScheduleService scheduleService) {
        this.itemMapper = itemMapper;
        this.scheduleService = scheduleService;
    }

    // ---------------------------------------------------------------- 数据结构

    @Data
    public static class ParsedRow {
        private int rowNo;
        private String name;
        private String system;
        private String mode;
        private String cycle;
        private String content;
        private String owner;
        /** 月份 → 周期代码 */
        private Map<Integer, String> months = new LinkedHashMap<>();
        /** 起始月提示：取源表里最早标记的月份，重排时按它对齐 */
        private Integer startMonthHint;
    }

    @Data
    public static class Parsed {
        private String sheetName;
        private int headerRow;
        private String fileName;
        private List<ParsedRow> items = new ArrayList<>();
        private List<String> warnings = new ArrayList<>();
        private List<ImportPreviewVo.Conflict> conflicts = new ArrayList<>();
        /** 文件内重名：同名第 2 行起的行号（严格模式下整行跳过） */
        private Set<Integer> duplicateRows = new LinkedHashSet<>();
    }

    private static class Cached {
        Parsed parsed;
        long at;
        Long userId;
    }

    // ---------------------------------------------------------------- 预览

    public ImportPreviewVo preview(MultipartFile file, Integer year, Long userId) {
        Parsed parsed = parse(file);
        int y = year == null ? java.time.LocalDate.now().getYear() : year;

        Set<String> existing = itemMapper.selectList(new LambdaQueryWrapper<MntItem>()).stream()
                .map(MntItem::getName).collect(Collectors.toCollection(LinkedHashSet::new));

        ImportPreviewVo vo = new ImportPreviewVo();
        vo.setFileName(parsed.getFileName());
        vo.setSheetName(parsed.getSheetName());
        vo.setHeaderRow(parsed.getHeaderRow());
        vo.setYear(y);
        vo.setWarnings(parsed.getWarnings());
        vo.setConflicts(parsed.getConflicts());

        Set<String> conflictKeys = parsed.getConflicts().stream()
                .map(c -> c.getRow() + "#" + c.getMonth()).collect(Collectors.toCollection(HashSet::new));

        int workCount = 0;
        int conflictCells = 0;
        List<ImportPreviewVo.Row> rows = new ArrayList<>();
        for (ParsedRow p : parsed.getItems()) {
            boolean dup = parsed.getDuplicateRows().contains(p.getRowNo());
            ImportPreviewVo.Row r = new ImportPreviewVo.Row();
            r.setRow(p.getRowNo());
            r.setName(p.getName());
            r.setSystem(p.getSystem());
            r.setSystemLabel(MntConstants.sysLabel(p.getSystem()));
            r.setMode(p.getMode());
            r.setModeLabel(MntConstants.modeLabel(p.getMode()));
            r.setCycle(p.getCycle());
            r.setCycleLabel(MntConstants.cycleLabel(p.getCycle()));
            r.setContent(p.getContent());
            r.setOwner(p.getOwner());
            r.setMonths(p.getMonths());
            r.setExists(existing.contains(p.getName()));
            r.setDuplicate(dup);
            r.setHasConflict(dup);

            int n = 0;
            for (Map.Entry<Integer, String> e : p.getMonths().entrySet()) {
                if (conflictKeys.contains(p.getRowNo() + "#" + e.getKey())) {
                    r.setHasConflict(true);
                    conflictCells++;
                    continue;
                }
                n += MntConstants.CYCLE_HALF.equals(e.getValue()) ? 2 : 1;
            }
            r.setWorkCount(n);
            workCount += n;
            if (p.getMonths().isEmpty() && !dup) {
                vo.getNoSchedule().add(p.getName());
            }
            rows.add(r);
        }
        vo.setItems(rows);
        vo.setItemCount(rows.size());
        int newCount = (int) rows.stream().filter(x -> !Boolean.TRUE.equals(x.getExists())).count();
        vo.setNewCount(newCount);
        vo.setUpdateCount(rows.size() - newCount);
        vo.setWorkCount(workCount);
        vo.setConflictCount(parsed.getConflicts().size());
        vo.setSkippedCount(conflictCells);

        String token = UUID.randomUUID().toString().replace("-", "");
        Cached c = new Cached();
        c.parsed = parsed;
        c.at = System.currentTimeMillis();
        c.userId = userId;
        // 先清过期与超限（给新 token 留出位置），再写入；写入后缓存不超过 MAX_CACHE 条
        evict();
        cache.put(token, c);
        vo.setToken(token);
        return vo;
    }

    // ---------------------------------------------------------------- 提交

    @Transactional
    public Map<String, Object> commit(ImportCommitRequest req, Long userId) {
        Cached c = cache.get(req.getToken());
        if (c == null || System.currentTimeMillis() - c.at > TOKEN_TTL_MS) {
            throw BizException.param("预览已过期，请重新上传文件");
        }
        if (c.userId != null && !c.userId.equals(userId)) {
            throw BizException.forbidden("预览令牌不属于当前用户");
        }
        Parsed parsed = c.parsed;
        int year = req.getYear();
        boolean strict = req.getStrict() == null || req.getStrict();
        // 默认 false：清年属破坏性动作，必须显式传 true（且只清空白未完成作业，见 D-A / D-D 口径）
        boolean clearYear = Boolean.TRUE.equals(req.getClearYear());

        Set<String> skip = strict
                ? parsed.getConflicts().stream().map(x -> x.getRow() + "#" + x.getMonth())
                .collect(Collectors.toCollection(HashSet::new))
                : Set.of();
        Set<Integer> duplicateRows = parsed.getDuplicateRows();

        AuditContext.setBefore("{\"year\":" + year + ",\"clearYear\":" + clearYear + "}");
        AuditContext.setTargetId((long) year);

        int clearedN = 0;
        int keptN = 0;
        if (clearYear) {
            MntScheduleService.SlotWriteResult cleared = scheduleService.clearYearDisposable(year);
            clearedN = cleared.getDropped();
            keptN = cleared.getKept();
        }

        Map<String, Long> existing = new HashMap<>();
        for (MntItem it : itemMapper.selectList(new LambdaQueryWrapper<MntItem>())) {
            existing.put(it.getName(), it.getId());
        }

        int nNew = 0;
        int nUpd = 0;
        int nWork = 0;
        int skipped = 0;
        for (ParsedRow p : parsed.getItems()) {
            if (strict && duplicateRows.contains(p.getRowNo())) {
                // 文件内重名：整行跳过，不覆盖第一行（非严格模式才按原逻辑覆盖）
                skipped += Math.max(1, p.getMonths().size());
                continue;
            }
            Long itemId = existing.get(p.getName());
            int startMonth = p.getMonths().isEmpty() ? 1
                    : p.getMonths().keySet().stream().min(Comparator.naturalOrder()).orElse(1);
            if (itemId == null) {
                MntItem it = new MntItem();
                it.setName(p.getName());
                it.setSystem(p.getSystem());
                it.setMode(p.getMode());
                it.setCycle(p.getCycle());
                it.setContent(p.getContent());
                it.setOwner(p.getOwner());
                it.setStartMonth(startMonth);
                it.setAnchorDay(MntConstants.DEFAULT_ANCHOR);
                it.setActive(1);
                itemMapper.insert(it);
                itemId = it.getId();
                existing.put(p.getName(), itemId);
                nNew++;
            } else {
                MntItem it = itemMapper.selectById(itemId);
                if (it != null) {
                    it.setSystem(p.getSystem());
                    it.setMode(p.getMode());
                    it.setCycle(p.getCycle());
                    it.setContent(p.getContent());
                    it.setOwner(p.getOwner());
                    if (p.getStartMonthHint() != null) {
                        it.setStartMonth(p.getStartMonthHint());
                    }
                    itemMapper.updateById(it);
                    nUpd++;
                }
            }

            for (Map.Entry<Integer, String> e : p.getMonths().entrySet()) {
                if (skip.contains(p.getRowNo() + "#" + e.getKey())) {
                    skipped++;
                    continue;
                }
                MntScheduleService.SlotWriteResult res = scheduleService.syncCell(itemId, year, e.getKey(),
                        e.getValue(), MntConstants.DEFAULT_ANCHOR);
                nWork += res.getWorks();
                keptN += res.getKept();
            }
        }

        cache.remove(req.getToken());
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("items", nNew + nUpd);
        stats.put("newItems", nNew);
        stats.put("updateItems", nUpd);
        stats.put("works", nWork);
        stats.put("cleared", clearedN);
        stats.put("kept", keptN);
        stats.put("skipped", skipped);
        stats.put("conflicts", parsed.getConflicts().size());
        stats.put("year", year);
        log.info("维保计划导入 year={} 新增 {} / 更新 {} / 作业 {} / 清理空白 {} / 保留 {} / 跳过 {}",
                year, nNew, nUpd, nWork, clearedN, keptN, skipped);
        return stats;
    }

    // ---------------------------------------------------------------- 解析

    public Parsed parse(MultipartFile file) {
        Map<String, List<List<String>>> sheets = SheetReader.readAll(file);
        if (sheets.isEmpty()) {
            throw BizException.param("文件里没有可读的工作表");
        }
        String sheetName = pickSheet(sheets);
        List<List<String>> rows = sheets.get(sheetName);

        int headerRow = -1;
        List<String> header = null;
        for (int i = 0; i < Math.min(rows.size(), MAX_SCAN_ROW); i++) {
            List<String> line = rows.get(i);
            if (line == null) {
                continue;
            }
            if (line.stream().anyMatch(s -> s != null && s.contains("维保名称"))) {
                headerRow = i;
                header = line;
                break;
            }
        }
        if (header == null) {
            throw BizException.param("没找到表头：表中需要有一列标题包含「维保名称」");
        }

        int cName = findCol(header, Set.of("维保名称"));
        if (cName < 0) {
            throw BizException.param("没找到「维保名称」列");
        }
        int cSystem = findCol(header, Set.of("所属系统", "系统"));
        int cMode = findCol(header, Set.of("执行方式", "维保方式", "方式"));
        int cCycle = findCol(header, Set.of("维保周期", "周期"));
        int cContent = findCol(header, Set.of("维保内容", "内容"));
        int cOwner = findCol(header, Set.of("执行责任方", "责任方", "负责人", "班组", "执行人"));
        Map<Integer, Integer> monthCols = monthColumns(header);

        Parsed parsed = new Parsed();
        parsed.setSheetName(sheetName);
        parsed.setHeaderRow(headerRow + 1);
        parsed.setFileName(file == null ? "" : file.getOriginalFilename());
        if (monthCols.isEmpty()) {
            parsed.getWarnings().add("没有识别到「1月—12月」月份列，只会导入项目，不会生成排程");
        }

        for (int i = headerRow + 1; i < rows.size(); i++) {
            List<String> line = rows.get(i);
            if (line == null) {
                continue;
            }
            String name = cell(line, cName);
            if (!StringUtils.hasText(name) || name.startsWith("【") || name.equals("合计")
                    || name.equals("小计") || name.equals("备注") || name.equals("续上表")) {
                continue;
            }
            ParsedRow p = new ParsedRow();
            p.setRowNo(i + 1);
            p.setName(name);

            String rawCycle = cell(line, cCycle);
            String cycle = MntConstants.detectCycle(rawCycle);
            if (cycle == null) {
                if (StringUtils.hasText(rawCycle)) {
                    parsed.getWarnings().add("第 " + (i + 1) + " 行「" + name + "」周期写作「" + rawCycle
                            + "」，已按「月度」处理");
                }
                cycle = MntConstants.CYCLE_MONTH;
            }
            p.setCycle(cycle);
            p.setSystem(MntConstants.normalizeSystem(cell(line, cSystem)));
            p.setMode(MntConstants.normalizeMode(cell(line, cMode)));
            p.setContent(cell(line, cContent));
            p.setOwner(cell(line, cOwner));

            for (Map.Entry<Integer, Integer> e : monthCols.entrySet()) {
                String text = cell(line, e.getValue());
                if (!StringUtils.hasText(text)) {
                    continue;
                }
                String code = MntConstants.detectCycle(text);
                if (code == null) {
                    if (text.contains("×2") || text.contains("2次") || text.contains("两次")) {
                        code = MntConstants.CYCLE_HALF;
                    } else if (text.matches(".*[○✓√●◇△!].*")) {
                        // 只写了「○」没写周期，按项目周期走
                        code = cycle;
                    }
                }
                if (code != null) {
                    p.getMonths().put(e.getKey(), code);
                }
            }
            if (!p.getMonths().isEmpty()) {
                p.setStartMonthHint(p.getMonths().keySet().stream().min(Comparator.naturalOrder()).orElse(1));
            }
            parsed.getItems().add(p);
        }
        if (parsed.getItems().isEmpty()) {
            throw BizException.param("表头下方没有读到任何维保项目");
        }
        Set<String> seenNames = new HashSet<>();
        Set<Integer> dupRows = new LinkedHashSet<>();
        for (ParsedRow p : parsed.getItems()) {
            if (!seenNames.add(p.getName())) {
                dupRows.add(p.getRowNo());
            }
        }
        parsed.setDuplicateRows(dupRows);
        parsed.setConflicts(auditConflicts(parsed.getItems()));
        return parsed;
    }

    /** 找「周期说季度却排了 2 月」这类源表脏数据 + 文件内重名行 */
    public List<ImportPreviewVo.Conflict> auditConflicts(List<ParsedRow> items) {
        List<ImportPreviewVo.Conflict> out = new ArrayList<>();

        // ① 文件内重名：同名第 2 行起标冲突（预览提示；严格模式提交时整行跳过）
        Map<String, Integer> firstRowByName = new HashMap<>();
        Set<Integer> dupRowNos = new HashSet<>();
        for (ParsedRow p : items) {
            Integer first = firstRowByName.putIfAbsent(p.getName(), p.getRowNo());
            if (first == null) {
                continue;
            }
            dupRowNos.add(p.getRowNo());
            if (p.getMonths().isEmpty()) {
                ImportPreviewVo.Conflict c = new ImportPreviewVo.Conflict();
                c.setRow(p.getRowNo());
                c.setName(p.getName());
                c.setCycle(p.getCycle());
                c.setCycleLabel(MntConstants.cycleLabel(p.getCycle()));
                c.setReason("DUPLICATE_IN_FILE");
                c.setMsg("第 " + p.getRowNo() + " 行「" + p.getName() + "」与第 " + first
                        + " 行重名，严格模式下跳过整行");
                out.add(c);
            } else {
                for (Map.Entry<Integer, String> e : p.getMonths().entrySet()) {
                    String code = e.getValue();
                    ImportPreviewVo.Conflict c = new ImportPreviewVo.Conflict();
                    c.setRow(p.getRowNo());
                    c.setName(p.getName());
                    c.setMonth(e.getKey());
                    c.setCode(code);
                    c.setCodeLabel(MntConstants.cycleLabel(code));
                    c.setCycle(p.getCycle());
                    c.setCycleLabel(MntConstants.cycleLabel(p.getCycle()));
                    c.setReason("DUPLICATE_IN_FILE");
                    c.setMsg("第 " + p.getRowNo() + " 行「" + p.getName() + "」与第 " + first
                            + " 行重名，严格模式下跳过该行（含 " + e.getKey() + " 月）");
                    out.add(c);
                }
            }
        }

        // ② 周期与落月不一致
        for (ParsedRow p : items) {
            if (dupRowNos.contains(p.getRowNo())) {
                continue;
            }
            String cycle = p.getCycle();
            if (!(MntConstants.CYCLE_QUARTER.equals(cycle)
                    || MntConstants.CYCLE_HALF_YEAR.equals(cycle)
                    || MntConstants.CYCLE_YEAR.equals(cycle))) {
                continue;
            }
            Set<Integer> canon = p.getMonths().entrySet().stream()
                    .filter(e -> cycle.equals(e.getValue()))
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            Set<Integer> anchors = canon.isEmpty()
                    ? new HashSet<>(MntConstants.standardMonths(cycle, 1))
                    : canon;
            for (Map.Entry<Integer, String> e : p.getMonths().entrySet()) {
                String code = e.getValue();
                if ((MntConstants.CYCLE_MONTH.equals(code) || MntConstants.CYCLE_HALF.equals(code))
                        && !anchors.contains(e.getKey())) {
                    ImportPreviewVo.Conflict c = new ImportPreviewVo.Conflict();
                    c.setRow(p.getRowNo());
                    c.setName(p.getName());
                    c.setMonth(e.getKey());
                    c.setCode(code);
                    c.setCodeLabel(MntConstants.cycleLabel(code));
                    c.setCycle(cycle);
                    c.setCycleLabel(MntConstants.cycleLabel(cycle));
                    c.setReason("CYCLE_MONTH");
                    c.setMsg("第 " + p.getRowNo() + " 行「" + p.getName() + "」" + e.getKey()
                            + " 月标为「" + MntConstants.cycleLabel(code) + "」，但该项目周期是「"
                            + MntConstants.cycleLabel(cycle) + "」，实际作业月为 "
                            + anchors.stream().sorted().map(String::valueOf).collect(Collectors.joining(",")) + " 月");
                    out.add(c);
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 工具

    private String pickSheet(Map<String, List<List<String>>> sheets) {
        for (String key : sheets.keySet()) {
            if (key.contains("年度") || key.contains("维保计划")) {
                return key;
            }
        }
        for (Map.Entry<String, List<List<String>>> e : sheets.entrySet()) {
            for (int i = 0; i < Math.min(e.getValue().size(), MAX_SCAN_ROW); i++) {
                List<String> line = e.getValue().get(i);
                if (line != null && line.stream().anyMatch(s -> s != null && s.contains("维保名称"))) {
                    return e.getKey();
                }
            }
        }
        return sheets.keySet().iterator().next();
    }

    private static int findCol(List<String> header, Set<String> keys) {
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) {
                continue;
            }
            for (String k : keys) {
                if (h.contains(k)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static Map<Integer, Integer> monthColumns(List<String> header) {
        Map<Integer, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) {
                continue;
            }
            Matcher m = MONTH_HEADER.matcher(h);
            if (m.find()) {
                int n;
                try {
                    n = Integer.parseInt(m.group(1));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (n >= 1 && n <= 12 && !out.containsKey(n)) {
                    out.put(n, i);
                }
            }
        }
        // 保证按月升序
        Map<Integer, Integer> sorted = new LinkedHashMap<>();
        out.keySet().stream().sorted().forEach(k -> sorted.put(k, out.get(k)));
        return sorted;
    }

    private static String cell(List<String> line, int idx) {
        if (idx < 0 || line == null || idx >= line.size()) {
            return "";
        }
        String v = line.get(idx);
        return v == null ? "" : v.trim();
    }

    private void evict() {
        long now = System.currentTimeMillis();
        cache.entrySet().removeIf(e -> now - e.getValue().at > TOKEN_TTL_MS);
        // 容量上限：按时间逐出最旧，给即将写入的新预览留出位置（保持 put 后 <= MAX_CACHE）
        while (cache.size() >= MAX_CACHE) {
            String oldestKey = null;
            long oldestAt = Long.MAX_VALUE;
            for (Map.Entry<String, Cached> e : cache.entrySet()) {
                if (e.getValue().at < oldestAt) {
                    oldestAt = e.getValue().at;
                    oldestKey = e.getKey();
                }
            }
            if (oldestKey == null) {
                break;
            }
            cache.remove(oldestKey);
        }
    }
}
