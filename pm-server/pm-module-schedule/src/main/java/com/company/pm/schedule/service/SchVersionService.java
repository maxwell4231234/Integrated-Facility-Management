package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.CompareVo;
import com.company.pm.schedule.dto.vo.VersionVo;
import com.company.pm.schedule.entity.SchSchedule;
import com.company.pm.schedule.entity.SchStaff;
import com.company.pm.schedule.entity.SchShift;
import com.company.pm.schedule.entity.SchVersion;
import com.company.pm.schedule.mapper.SchScheduleMapper;
import com.company.pm.schedule.mapper.SchShiftMapper;
import com.company.pm.schedule.mapper.SchStaffMapper;
import com.company.pm.schedule.mapper.SchVersionMapper;
import com.company.pm.system.service.UserService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 排班版本：保存/确认/回滚各生成一条快照，历史不覆盖。
 * 回滚 = 用旧快照覆盖当月明细，然后**再生成一个新版本**，所以历史链条完整。
 */
@Service
public class SchVersionService {

    private static final Logger log = LoggerFactory.getLogger(SchVersionService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SchVersionMapper versionMapper;
    private final SchScheduleMapper scheduleMapper;
    private final SchStaffMapper staffMapper;
    private final SchShiftMapper shiftMapper;
    private final UserService userService;

    /** 单实例部署下按「年-月」串行生成版本号，配合库表唯一键重试兜底并发冲突 */
    private final ConcurrentHashMap<String, Object> monthLocks = new ConcurrentHashMap<>();

    public SchVersionService(SchVersionMapper versionMapper, SchScheduleMapper scheduleMapper,
                             SchStaffMapper staffMapper, SchShiftMapper shiftMapper,
                             UserService userService) {
        this.versionMapper = versionMapper;
        this.scheduleMapper = scheduleMapper;
        this.staffMapper = staffMapper;
        this.shiftMapper = shiftMapper;
        this.userService = userService;
    }

    // ---------------------------------------------------------------- 查询

    public List<VersionVo> list(int year, int month) {
        year = SchConstants.requireYear(year);
        month = SchConstants.requireMonth(month);
        // 列表只要摘要，不加载 snapshot_json 大字段
        List<SchVersion> versions = versionMapper.selectList(new LambdaQueryWrapper<SchVersion>()
                .select(SchVersion::getId, SchVersion::getYear, SchVersion::getMonth,
                        SchVersion::getVersionNo, SchVersion::getAction, SchVersion::getCellCount,
                        SchVersion::getChangeSummary, SchVersion::getCreatedBy, SchVersion::getCreatedAt)
                .eq(SchVersion::getYear, year).eq(SchVersion::getMonth, month)
                .orderByDesc(SchVersion::getVersionNo));
        Set<Long> userIds = versions.stream().map(SchVersion::getCreatedBy)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = userIds.isEmpty() ? Map.of() : userService.nameMap(userIds);
        List<VersionVo> vos = new ArrayList<>();
        for (SchVersion v : versions) {
            vos.add(toVo(v, names));
        }
        return vos;
    }

    public VersionVo toVo(SchVersion v, Map<Long, String> names) {
        VersionVo vo = new VersionVo();
        vo.setId(v.getId());
        vo.setYear(v.getYear());
        vo.setMonth(v.getMonth());
        vo.setVersionNo(v.getVersionNo());
        vo.setAction(v.getAction());
        vo.setActionLabel(SchConstants.actionLabel(v.getAction()));
        vo.setCellCount(v.getCellCount());
        vo.setChangeSummary(v.getChangeSummary());
        vo.setCreatedAt(v.getCreatedAt());
        vo.setCreatedByName(v.getCreatedBy() == null ? null : names.get(v.getCreatedBy()));
        return vo;
    }

    public SchVersion getEntity(Long id) {
        SchVersion v = versionMapper.selectById(id);
        if (v == null) {
            throw BizException.notFound("版本不存在或已删除");
        }
        return v;
    }

    // ---------------------------------------------------------------- 生成快照

    /** 把当月明细拍成快照存一条版本，返回新版本。并发同月插入撞唯一键时重试，仍失败返回 1009。 */
    @Transactional
    public SchVersion snapshot(int year, int month, String action, String summary) {
        year = SchConstants.requireYear(year);
        month = SchConstants.requireMonth(month);
        List<SchSchedule> rows = scheduleMapper.selectList(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month)
                .orderByAsc(SchSchedule::getDay).orderByAsc(SchSchedule::getStaffId));
        // 只按快照里出现的 id 批量取姓名，不整表加载人员/班次
        Set<Long> staffIds = new HashSet<>();
        Set<Long> shiftIds = new HashSet<>();
        for (SchSchedule r : rows) {
            if (r.getStaffId() != null) {
                staffIds.add(r.getStaffId());
            }
            if (r.getShiftId() != null) {
                shiftIds.add(r.getShiftId());
            }
            if (r.getSubstituteFor() != null) {
                staffIds.add(r.getSubstituteFor());
            }
        }
        Map<Long, String> staffNames = new HashMap<>();
        if (!staffIds.isEmpty()) {
            for (SchStaff s : staffMapper.selectBatchIds(staffIds)) {
                staffNames.put(s.getId(), s.getName());
            }
        }
        Map<Long, String> shiftNames = new HashMap<>();
        if (!shiftIds.isEmpty()) {
            for (SchShift s : shiftMapper.selectBatchIds(shiftIds)) {
                shiftNames.put(s.getId(), s.getName());
            }
        }

        List<Map<String, Object>> cells = new ArrayList<>();
        for (SchSchedule r : rows) {
            Map<String, Object> c = new HashMap<>();
            c.put("staffId", r.getStaffId());
            c.put("staffName", staffNames.getOrDefault(r.getStaffId(), "-"));
            c.put("day", r.getDay());
            c.put("postId", r.getPostId());
            c.put("shiftId", r.getShiftId());
            c.put("shiftName", shiftNames.getOrDefault(r.getShiftId(), "-"));
            c.put("source", r.getSource());
            c.put("status", r.getStatus());
            c.put("isSubstitute", r.getIsSubstitute() == null ? 0 : r.getIsSubstitute());
            // 跨岗位替岗的 postId 归属「被顶的岗位」，必须原样存进快照，否则回滚后缺口会算错
            if (r.getSubstituteFor() != null) {
                c.put("substituteFor", r.getSubstituteFor());
                c.put("substituteForName", staffNames.getOrDefault(r.getSubstituteFor(), "-"));
            }
            cells.add(c);
        }

        SchVersion v = new SchVersion();
        v.setYear(year);
        v.setMonth(month);
        v.setAction(action);
        v.setCellCount(cells.size());
        v.setChangeSummary(summary == null || summary.isBlank()
                ? SchConstants.actionLabel(action) + "（" + cells.size() + " 个班次）" : summary);
        v.setSnapshotJson(JsonUtils.toJson(cells));

        Object lock = monthLocks.computeIfAbsent(year + "-" + month, k -> new Object());
        synchronized (lock) {
            for (int attempt = 0; attempt < 6; attempt++) {
                try {
                    v.setId(null);
                    v.setVersionNo(versionMapper.nextVersionNo(year, month));
                    versionMapper.insert(v);
                    return v;
                } catch (DuplicateKeyException e) {
                    if (attempt == 5) {
                        log.warn("排班版本号并发冲突次数过多 {}-{}：{}", year, month, e.getMessage());
                        throw BizException.conflict("版本号生成冲突，请刷新后重试");
                    }
                    try {
                        Thread.sleep(40L * (attempt + 1));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw BizException.conflict("版本号生成冲突，请刷新后重试");
                    }
                }
            }
        }
        throw BizException.conflict("版本号生成冲突，请刷新后重试");
    }

    // ---------------------------------------------------------------- 对比

    public CompareVo compare(Long leftId, Long rightId) {
        SchVersion left = getEntity(leftId);
        SchVersion right = getEntity(rightId);
        if (!Objects.equals(left.getYear(), right.getYear()) || !Objects.equals(left.getMonth(), right.getMonth())) {
            throw BizException.param("只能对比同一个月的两个版本");
        }
        Map<String, Map<String, Object>> leftCells = parse(left.getSnapshotJson());
        Map<String, Map<String, Object>> rightCells = parse(right.getSnapshotJson());

        CompareVo vo = new CompareVo();
        Map<Long, String> names = Map.of();
        vo.setLeft(toVo(left, names));
        vo.setRight(toVo(right, names));

        Set<String> keys = new HashSet<>(leftCells.keySet());
        keys.addAll(rightCells.keySet());
        List<CompareVo.DiffItem> diffs = new ArrayList<>();
        for (String key : keys) {
            Map<String, Object> l = leftCells.get(key);
            Map<String, Object> r = rightCells.get(key);
            String lName = shiftLabel(l);
            String rName = shiftLabel(r);
            if (Objects.equals(lName, rName)) {
                continue;
            }
            CompareVo.DiffItem item = new CompareVo.DiffItem();
            Map<String, Object> any = l != null ? l : r;
            item.setStaffId(Long.valueOf(String.valueOf(any.get("staffId"))));
            item.setStaffName((String) any.get("staffName"));
            item.setDay(Integer.valueOf(String.valueOf(any.get("day"))));
            item.setLeftShift(lName == null ? "休息" : lName);
            item.setRightShift(rName == null ? "休息" : rName);
            item.setType(l == null ? "ADD" : (r == null ? "REMOVE" : "CHANGE"));
            diffs.add(item);
        }
        diffs.sort((a, b) -> {
            int c = a.getStaffName().compareTo(b.getStaffName());
            return c != 0 ? c : a.getDay().compareTo(b.getDay());
        });
        vo.setDiffs(diffs);
        return vo;
    }

    /** 版本对比里把「替岗」也带上，避免两版差一个人却看不出是替谁 */
    private String shiftLabel(Map<String, Object> c) {
        if (c == null) {
            return null;
        }
        String name = String.valueOf(c.getOrDefault("shiftName", "-"));
        Object flag = c.get("isSubstitute");
        if (flag == null || !"1".equals(String.valueOf(flag))) {
            return name;
        }
        Object who = c.get("substituteForName");
        return name + "（替" + (who == null ? "?" : who) + "）";
    }

    private Map<String, Map<String, Object>> parse(String json) {
        Map<String, Map<String, Object>> map = new HashMap<>();
        if (json == null || json.isBlank()) {
            return map;
        }
        try {
            List<Map<String, Object>> list = MAPPER.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
            for (Map<String, Object> c : list) {
                map.put(c.get("staffId") + ":" + c.get("day"), c);
            }
        } catch (Exception e) {
            log.warn("解析排班快照失败：{}", e.getMessage());
        }
        return map;
    }

    // ---------------------------------------------------------------- 确认

    /** 确认当月排班：拍一条 CONFIRM 快照，表示这版已发布给班组执行。 */
    @Transactional
    public Map<String, Object> confirm(int year, int month) {
        year = SchConstants.requireYear(year);
        month = SchConstants.requireMonth(month);
        Long count = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getYear, year).eq(SchSchedule::getMonth, month));
        if (count == null || count == 0) {
            throw BizException.param(year + " 年 " + month + " 月还没有排班，无法确认");
        }
        String summary = "确认 " + year + " 年 " + month + " 月排班（" + count + " 个班次），操作人："
                + currentUserName();
        SchVersion v = snapshot(year, month, SchConstants.ACTION_CONFIRM, summary);
        AuditContext.setTargetId(v.getId());
        Map<String, Object> ret = new HashMap<>();
        ret.put("versionId", v.getId());
        ret.put("versionNo", v.getVersionNo());
        ret.put("cellCount", count);
        ret.put("message", summary);
        return ret;
    }

    // ---------------------------------------------------------------- 回滚

    /** 回滚：用旧快照覆盖当月明细，然后记一个新版本（action=ROLLBACK），历史版本不动。 */
    @Transactional
    public Map<String, Object> rollback(Long versionId) {
        SchVersion target = getEntity(versionId);
        int year = target.getYear();
        int month = target.getMonth();
        List<Map<String, Object>> cells = parseList(target.getSnapshotJson());
        AuditContext.setTargetId(target.getId());

        // 按快照里的人员/班次 id 批量查，避免逐格 selectById 的 N+1
        Set<Long> staffIds = new HashSet<>();
        Set<Long> shiftIds = new HashSet<>();
        for (Map<String, Object> c : cells) {
            try {
                if (c.get("staffId") != null) {
                    staffIds.add(Long.valueOf(String.valueOf(c.get("staffId"))));
                }
                if (c.get("shiftId") != null) {
                    shiftIds.add(Long.valueOf(String.valueOf(c.get("shiftId"))));
                }
            } catch (NumberFormatException ignored) {
                // 脏快照按失效格跳过
            }
        }
        Map<Long, SchStaff> staffs = new HashMap<>();
        if (!staffIds.isEmpty()) {
            for (SchStaff s : staffMapper.selectBatchIds(staffIds)) {
                staffs.put(s.getId(), s);
            }
        }
        Set<Long> aliveShiftIds = new HashSet<>();
        if (!shiftIds.isEmpty()) {
            for (SchShift s : shiftMapper.selectBatchIds(shiftIds)) {
                aliveShiftIds.add(s.getId());
            }
        }

        scheduleMapper.deleteByMonth(year, month);
        int restored = 0;
        int skipped = 0;
        for (Map<String, Object> c : cells) {
            Long staffId;
            Long shiftId;
            Integer day;
            try {
                staffId = Long.valueOf(String.valueOf(c.get("staffId")));
                shiftId = Long.valueOf(String.valueOf(c.get("shiftId")));
                day = Integer.valueOf(String.valueOf(c.get("day")));
            } catch (NumberFormatException e) {
                skipped++;
                continue;
            }
            SchStaff staff = staffs.get(staffId);
            if (staff == null || !aliveShiftIds.contains(shiftId)) {
                skipped++;
                continue;
            }
            SchSchedule row = new SchSchedule();
            row.setYear(year);
            row.setMonth(month);
            row.setDay(day);
            row.setStaffId(staffId);
            // 老快照没有 postId，退回按人员岗位推导；新快照优先用快照里的（跨岗位替岗要靠它）
            row.setPostId(c.get("postId") == null ? staff.getPostId()
                    : Long.valueOf(String.valueOf(c.get("postId"))));
            row.setShiftId(shiftId);
            row.setStatus(c.get("status") == null ? SchConstants.STATUS_WORK
                    : String.valueOf(c.get("status")));
            row.setSource(c.get("source") == null ? SchConstants.SOURCE_MANUAL
                    : String.valueOf(c.get("source")));
            row.setIsSubstitute(c.get("isSubstitute") == null ? 0
                    : Integer.valueOf(String.valueOf(c.get("isSubstitute"))));
            if (c.get("substituteFor") != null) {
                row.setSubstituteFor(Long.valueOf(String.valueOf(c.get("substituteFor"))));
            }
            scheduleMapper.insert(row);
            restored++;
        }

        String summary = "回滚到 v" + target.getVersionNo() + "（恢复 " + restored + " 个班次"
                + (skipped > 0 ? "，跳过 " + skipped + " 个已失效人员/班次" : "") + "）";
        SchVersion v = snapshot(year, month, SchConstants.ACTION_ROLLBACK, summary);
        Map<String, Object> ret = new HashMap<>();
        ret.put("versionNo", v.getVersionNo());
        ret.put("restored", restored);
        ret.put("skipped", skipped);
        ret.put("message", summary);
        return ret;
    }

    private List<Map<String, Object>> parseList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            throw BizException.param("版本快照损坏，无法回滚");
        }
    }

    // ---------------------------------------------------------------- 内部

    /** 当前操作人姓名，写进变更摘要 */
    public String currentUserName() {
        String name = UserContext.realName();
        return name == null || name.isBlank() ? "系统" : name;
    }
}
