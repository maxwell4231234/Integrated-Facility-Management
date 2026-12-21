package com.company.pm.schedule.service;

import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.PersonSaveRequest;
import com.company.pm.schedule.dto.vo.ImportResultVo;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchCoverageDemand;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.entity.SchTeam;
import com.company.pm.schedule.excel.DemandImportRow;
import com.company.pm.schedule.excel.PersonImportRow;
import com.company.pm.schedule.mapper.SchCoverageDemandMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPositionMapper;
import com.company.pm.schedule.mapper.SchQualificationMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import com.company.pm.schedule.mapper.SchTeamMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 排班人员 / 覆盖需求 Excel 导入与模板下载（PRD 4.1、4.3）。
 *
 * <p>逐行处理，单行失败只记录错误不影响其它行；人员按工号判重，需求按「名称+岗位+班次」判重。
 * overwrite=false 时已存在行跳过；overwrite=true 时用表格内容更新已有记录（人员按非空列覆盖）。
 */
@Service
public class SchImportService {

    private static final DateTimeFormatter[] DATE_FMTS = {
            DateTimeFormatter.ofPattern("yyyy-M-d"), DateTimeFormatter.ofPattern("yyyy/M/d")};

    private final SchPersonService personService;
    private final SchCoverageService coverageService;
    private final SchPersonMapper personMapper;
    private final SchCoverageDemandMapper demandMapper;
    private final SchTeamMapper teamMapper;
    private final SchPositionMapper positionMapper;
    private final SchShiftTemplateMapper shiftMapper;
    private final SchQualificationMapper qualificationMapper;

    public SchImportService(SchPersonService personService, SchCoverageService coverageService,
                            SchPersonMapper personMapper, SchCoverageDemandMapper demandMapper,
                            SchTeamMapper teamMapper, SchPositionMapper positionMapper,
                            SchShiftTemplateMapper shiftMapper, SchQualificationMapper qualificationMapper) {
        this.personService = personService;
        this.coverageService = coverageService;
        this.personMapper = personMapper;
        this.demandMapper = demandMapper;
        this.teamMapper = teamMapper;
        this.positionMapper = positionMapper;
        this.shiftMapper = shiftMapper;
        this.qualificationMapper = qualificationMapper;
    }

    // ---------------------------------------------------------------- 模板

    public void personTemplate(HttpServletResponse response) {
        List<PersonImportRow> rows = new ArrayList<>();
        PersonImportRow r = new PersonImportRow();
        r.setName("张三");
        r.setStaffNo("E10001");
        r.setPhone("13800001234");
        r.setTeamName("维修班组");
        r.setPrimaryPositionName("维修工");
        r.setEmploymentStatus("在职");
        r.setAllowNight("是");
        r.setHolidayWork("是");
        r.setExtraPositionNames("");
        r.setQualificationName("电工证");
        r.setCertNo("DG-2026-0001");
        r.setQualValidTo("2028-12-31");
        r.setPreferredShiftName("白班");
        r.setMaxWeeklyHours("40");
        r.setMaxContinuousDays("6");
        r.setMinRestHours("11");
        r.setRemark("示例行，导入前请删除");
        rows.add(r);
        ExcelHelper.write(response, "排班人员导入模板", "排班人员", PersonImportRow.class, rows);
    }

    public void demandTemplate(HttpServletResponse response) {
        List<DemandImportRow> rows = new ArrayList<>();
        DemandImportRow r = new DemandImportRow();
        r.setName("维修工-白班");
        r.setPositionName("维修工");
        r.setShiftName("白班");
        r.setMinCount("2");
        r.setMaxCount("2");
        r.setPriority("1");
        r.setAllowOverstaff("否");
        r.setTemplateType("每日");
        r.setWeekdays("");
        r.setDateFrom("2027-01-01");
        r.setDateTo("2027-01-31");
        r.setActive("是");
        r.setRemark("示例行，导入前请删除");
        rows.add(r);
        ExcelHelper.write(response, "覆盖需求导入模板", "覆盖需求", DemandImportRow.class, rows);
    }

    // ---------------------------------------------------------------- 人员导入

    public ImportResultVo importPersons(MultipartFile file, boolean overwrite) {
        List<IndexedRow<PersonImportRow>> rows = ExcelHelper.read(file, PersonImportRow.class);
        Map<String, Long> teamByName = nameMap(teamMapper.selectList(null), SchTeam::getName, SchTeam::getId);
        Map<String, Long> posByName = nameMap(positionMapper.selectList(null), SchPosition::getName, SchPosition::getId);
        Map<String, Long> shiftByName = nameMap(shiftMapper.selectList(null), SchShiftTemplate::getName, SchShiftTemplate::getId);
        Map<String, Long> qualByName = nameMap(qualificationMapper.selectList(null), SchQualification::getName, SchQualification::getId);
        List<SchPerson> existingPersons = personMapper.selectList(null);
        Map<String, SchPerson> personByStaffNo = new HashMap<>();
        for (SchPerson p : existingPersons) {
            if (StringUtils.hasText(p.getStaffNo())) {
                personByStaffNo.putIfAbsent(p.getStaffNo().trim(), p);
            }
        }

        ImportResultVo res = new ImportResultVo();
        for (IndexedRow<PersonImportRow> ir : rows) {
            PersonImportRow r = ir.getData();
            if (r == null || !StringUtils.hasText(r.getName())) {
                continue;
            }
            res.setTotal(res.getTotal() + 1);
            int rowNo = ir.getRowNo();
            try {
                String staffNo = trimToNull(r.getStaffNo());
                SchPerson exist = staffNo == null ? null : personByStaffNo.get(staffNo);
                if (exist != null && !overwrite) {
                    res.setSkipped(res.getSkipped() + 1);
                    continue;
                }
                PersonSaveRequest req = exist == null ? new PersonSaveRequest() : reqFromVo(personService.getVo(exist.getId()));
                req.setName(r.getName().trim());
                if (staffNo != null) {
                    req.setStaffNo(staffNo);
                }
                if (trimToNull(r.getPhone()) != null) {
                    req.setPhone(r.getPhone().trim());
                }
                if (trimToNull(r.getTeamName()) != null) {
                    Long teamId = teamByName.get(r.getTeamName().trim());
                    if (teamId == null) {
                        throw new IllegalArgumentException("班组不存在：" + r.getTeamName().trim());
                    }
                    req.setTeamId(teamId);
                }
                if (trimToNull(r.getPrimaryPositionName()) != null) {
                    Long posId = posByName.get(r.getPrimaryPositionName().trim());
                    if (posId == null) {
                        throw new IllegalArgumentException("主岗位不存在：" + r.getPrimaryPositionName().trim());
                    }
                    req.setPrimaryPositionId(posId);
                }
                if (exist == null && req.getPrimaryPositionId() == null) {
                    throw new IllegalArgumentException("主岗位不能为空");
                }
                if (trimToNull(r.getEmploymentStatus()) != null) {
                    req.setEmploymentStatus(dictCode(SchConstants.EMPLOYMENT_STATUS, r.getEmploymentStatus(), "在职状态"));
                }
                if (trimToNull(r.getAllowNight()) != null) {
                    req.setAllowNight(parseYesNo(r.getAllowNight(), "允许夜班"));
                }
                if (trimToNull(r.getHolidayWork()) != null) {
                    req.setHolidayWork(parseYesNo(r.getHolidayWork(), "节假日可排"));
                }
                if (trimToNull(r.getPreferredShiftName()) != null) {
                    Long sid = shiftByName.get(r.getPreferredShiftName().trim());
                    if (sid == null) {
                        throw new IllegalArgumentException("偏好班次不存在：" + r.getPreferredShiftName().trim());
                    }
                    req.setPreferredShiftId(sid);
                }
                if (trimToNull(r.getMaxWeeklyHours()) != null) {
                    req.setMaxWeeklyHours(parseInt(r.getMaxWeeklyHours(), "最大周工时"));
                }
                if (trimToNull(r.getMaxContinuousDays()) != null) {
                    req.setMaxContinuousDays(parseInt(r.getMaxContinuousDays(), "最大连续工作天数"));
                }
                if (trimToNull(r.getMinRestHours()) != null) {
                    req.setMinRestHours(parseInt(r.getMinRestHours(), "最小休息时长"));
                }
                if (trimToNull(r.getRemark()) != null) {
                    req.setRemark(r.getRemark().trim());
                }
                if (trimToNull(r.getExtraPositionNames()) != null) {
                    List<Long> posIds = req.getPositionIds() == null ? new ArrayList<>() : new ArrayList<>(req.getPositionIds());
                    if (req.getPrimaryPositionId() != null) {
                        posIds.add(req.getPrimaryPositionId());
                    }
                    for (String name : r.getExtraPositionNames().split("[,，、;；/]+")) {
                        if (!StringUtils.hasText(name)) {
                            continue;
                        }
                        Long pid = posByName.get(name.trim());
                        if (pid == null) {
                            throw new IllegalArgumentException("兼任岗位不存在：" + name.trim());
                        }
                        if (!posIds.contains(pid)) {
                            posIds.add(pid);
                        }
                    }
                    req.setPositionIds(posIds);
                } else if (req.getPrimaryPositionId() != null) {
                    List<Long> posIds = req.getPositionIds() == null ? new ArrayList<>() : new ArrayList<>(req.getPositionIds());
                    if (!posIds.contains(req.getPrimaryPositionId())) {
                        posIds.add(req.getPrimaryPositionId());
                    }
                    req.setPositionIds(posIds);
                }
                if (trimToNull(r.getQualificationName()) != null) {
                    Long qid = qualByName.get(r.getQualificationName().trim());
                    if (qid == null) {
                        throw new IllegalArgumentException("资质类型不存在：" + r.getQualificationName().trim());
                    }
                    LocalDate validTo = trimToNull(r.getQualValidTo()) == null ? null : parseDate(r.getQualValidTo());
                    if (validTo == null) {
                        throw new IllegalArgumentException("填写资质名称时「资质有效期至」不能为空");
                    }
                    List<PersonSaveRequest.QualItem> quals = req.getQuals() == null ? new ArrayList<>() : new ArrayList<>(req.getQuals());
                    PersonSaveRequest.QualItem old = null;
                    for (PersonSaveRequest.QualItem q : quals) {
                        if (qid.equals(q.getQualificationId())) {
                            old = q;
                            break;
                        }
                    }
                    if (old != null) {
                        quals.remove(old);
                    }
                    PersonSaveRequest.QualItem item = new PersonSaveRequest.QualItem();
                    item.setQualificationId(qid);
                    item.setCertNo(trimToNull(r.getCertNo()) == null ? (old == null ? null : old.getCertNo()) : r.getCertNo().trim());
                    item.setValidFrom(old != null && old.getValidFrom() != null ? old.getValidFrom() : LocalDate.now());
                    item.setValidTo(validTo);
                    item.setStatus(old != null && StringUtils.hasText(old.getStatus()) ? old.getStatus() : "VALID");
                    item.setRemark(old == null ? null : old.getRemark());
                    quals.add(item);
                    req.setQuals(quals);
                }
                if (exist == null) {
                    personService.create(req);
                    res.setCreated(res.getCreated() + 1);
                    if (staffNo != null) {
                        // 同批次后续行按工号判重
                        SchPerson created = personMapper.selectList(new LambdaQueryWrapper<SchPerson>()
                                .eq(SchPerson::getStaffNo, staffNo).last("limit 1")).stream().findFirst().orElse(null);
                        if (created != null) {
                            personByStaffNo.put(staffNo, created);
                        }
                    }
                } else {
                    personService.update(exist.getId(), req);
                    res.setUpdated(res.getUpdated() + 1);
                }
            } catch (Exception e) {
                res.setFailed(res.getFailed() + 1);
                res.getErrors().add("第 " + rowNo + " 行（" + r.getName().trim() + "）：" + rootMessage(e));
            }
        }
        res.setSummary("共 " + res.getTotal() + " 行：新增 " + res.getCreated() + "，更新 " + res.getUpdated()
                + "，跳过 " + res.getSkipped() + "，失败 " + res.getFailed());
        return res;
    }

    private PersonSaveRequest reqFromVo(SchVos.PersonVo pv) {
        PersonSaveRequest req = new PersonSaveRequest();
        req.setName(pv.getName());
        req.setStaffNo(pv.getStaffNo());
        req.setPhone(pv.getPhone());
        req.setTeamId(pv.getTeamId());
        req.setPrimaryPositionId(pv.getPrimaryPositionId());
        req.setEmploymentStatus(pv.getEmploymentStatus());
        req.setHireDate(pv.getHireDate());
        req.setAllowNight(pv.getAllowNight());
        req.setPreferredShiftId(pv.getPreferredShiftId());
        req.setHolidayWork(pv.getHolidayWork());
        req.setMaxWeeklyHours(pv.getMaxWeeklyHours());
        req.setMaxContinuousDays(pv.getMaxContinuousDays());
        req.setMinRestHours(pv.getMinRestHours());
        req.setUserId(pv.getUserId());
        req.setSortNo(pv.getSortNo());
        req.setActive(pv.getActive());
        req.setRemark(pv.getRemark());
        req.setPositionIds(pv.getPositionIds() == null ? new ArrayList<>() : new ArrayList<>(pv.getPositionIds()));
        List<PersonSaveRequest.QualItem> quals = new ArrayList<>();
        if (pv.getQuals() != null) {
            for (SchVos.PersonQualVo q : pv.getQuals()) {
                PersonSaveRequest.QualItem item = new PersonSaveRequest.QualItem();
                item.setQualificationId(q.getQualificationId());
                item.setCertNo(q.getCertNo());
                item.setValidFrom(q.getValidFrom());
                item.setValidTo(q.getValidTo());
                item.setStatus(q.getStatus());
                item.setRemark(q.getRemark());
                quals.add(item);
            }
        }
        req.setQuals(quals);
        return req;
    }

    // ---------------------------------------------------------------- 需求导入

    public ImportResultVo importDemands(MultipartFile file, boolean overwrite) {
        List<IndexedRow<DemandImportRow>> rows = ExcelHelper.read(file, DemandImportRow.class);
        Map<String, Long> posByName = nameMap(positionMapper.selectList(null), SchPosition::getName, SchPosition::getId);
        Map<String, Long> shiftByName = nameMap(shiftMapper.selectList(null), SchShiftTemplate::getName, SchShiftTemplate::getId);
        List<SchCoverageDemand> existing = demandMapper.selectList(null);

        ImportResultVo res = new ImportResultVo();
        for (IndexedRow<DemandImportRow> ir : rows) {
            DemandImportRow r = ir.getData();
            if (r == null || (!StringUtils.hasText(r.getPositionName()) && !StringUtils.hasText(r.getName()))) {
                continue;
            }
            res.setTotal(res.getTotal() + 1);
            int rowNo = ir.getRowNo();
            try {
                if (!StringUtils.hasText(r.getPositionName())) {
                    throw new IllegalArgumentException("岗位不能为空");
                }
                Long posId = posByName.get(r.getPositionName().trim());
                if (posId == null) {
                    throw new IllegalArgumentException("岗位不存在：" + r.getPositionName().trim());
                }
                if (!StringUtils.hasText(r.getShiftName())) {
                    throw new IllegalArgumentException("班次模板不能为空");
                }
                Long shiftId = shiftByName.get(r.getShiftName().trim());
                if (shiftId == null) {
                    throw new IllegalArgumentException("班次模板不存在：" + r.getShiftName().trim());
                }
                String name = trimToNull(r.getName());
                SchCoverageDemand exist = null;
                for (SchCoverageDemand d : existing) {
                    if (posId.equals(d.getPositionId()) && shiftId.equals(d.getShiftTemplateId())
                            && (name == null ? !StringUtils.hasText(d.getName()) : name.equals(d.getName()))) {
                        exist = d;
                        break;
                    }
                }
                if (exist != null && !overwrite) {
                    res.setSkipped(res.getSkipped() + 1);
                    continue;
                }
                SchCoverageDemand d = new SchCoverageDemand();
                if (exist != null) {
                    d.setId(exist.getId());
                }
                d.setName(name);
                d.setPositionId(posId);
                d.setShiftTemplateId(shiftId);
                if (trimToNull(r.getMinCount()) == null) {
                    throw new IllegalArgumentException("最少人数不能为空");
                }
                d.setMinCount(parseInt(r.getMinCount(), "最少人数"));
                d.setMaxCount(trimToNull(r.getMaxCount()) == null ? 0 : parseInt(r.getMaxCount(), "最多人数"));
                d.setPriority(trimToNull(r.getPriority()) == null ? 1 : parseInt(r.getPriority(), "优先级"));
                d.setAllowOverstaff(trimToNull(r.getAllowOverstaff()) == null ? 0 : parseYesNo(r.getAllowOverstaff(), "允许超配"));
                d.setTemplateType(normalizeTemplateType(r.getTemplateType()));
                d.setWeekdays(normalizeWeekdays(r.getWeekdays()));
                if (trimToNull(r.getDateFrom()) == null) {
                    throw new IllegalArgumentException("开始日期不能为空");
                }
                d.setDateFrom(parseDate(r.getDateFrom()));
                d.setDateTo(trimToNull(r.getDateTo()) == null ? null : parseDate(r.getDateTo()));
                d.setActive(trimToNull(r.getActive()) == null ? 1 : parseYesNo(r.getActive(), "启用"));
                d.setRemark(trimToNull(r.getRemark()));
                if ("CUSTOM".equals(d.getTemplateType()) && d.getWeekdays() == null) {
                    throw new IllegalArgumentException("自定义周期必须填写「星期」（1-7，逗号分隔）");
                }
                if (exist == null) {
                    Long id = coverageService.create(d);
                    SchCoverageDemand created = coverageService.getEntity(id);
                    existing.add(created);
                    res.setCreated(res.getCreated() + 1);
                } else {
                    coverageService.update(exist.getId(), d);
                    res.setUpdated(res.getUpdated() + 1);
                }
            } catch (Exception e) {
                res.setFailed(res.getFailed() + 1);
                res.getErrors().add("第 " + rowNo + " 行（" + (StringUtils.hasText(r.getName()) ? r.getName().trim()
                        : r.getPositionName() == null ? "" : r.getPositionName().trim()) + "）：" + rootMessage(e));
            }
        }
        res.setSummary("共 " + res.getTotal() + " 行：新增 " + res.getCreated() + "，更新 " + res.getUpdated()
                + "，跳过 " + res.getSkipped() + "，失败 " + res.getFailed());
        return res;
    }

    // ---------------------------------------------------------------- 工具

    private static <T> Map<String, Long> nameMap(List<T> list, Function<T, String> nameFn, Function<T, Long> idFn) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (T item : list) {
            String name = nameFn.apply(item);
            if (StringUtils.hasText(name)) {
                m.putIfAbsent(name.trim(), idFn.apply(item));
            }
        }
        return m;
    }

    private static String trimToNull(String s) {
        return s == null || !StringUtils.hasText(s) ? null : s.trim();
    }

    private static String dictCode(Map<String, String> dict, String raw, String field) {
        String s = raw.trim();
        for (Map.Entry<String, String> e : dict.entrySet()) {
            if (e.getKey().equalsIgnoreCase(s) || e.getValue().equals(s)) {
                return e.getKey();
            }
        }
        throw new IllegalArgumentException(field + "不合法：" + raw + "（可选：" + String.join("/", dict.values()) + "）");
    }

    private static Integer parseYesNo(String raw, String field) {
        String s = raw.trim();
        if (List.of("是", "1", "Y", "y", "true", "TRUE", "允许", "可排").contains(s)) {
            return 1;
        }
        if (List.of("否", "0", "N", "n", "false", "FALSE", "不允许", "不可排").contains(s)) {
            return 0;
        }
        throw new IllegalArgumentException(field + "请填写 是/否");
    }

    private static Integer parseInt(String raw, String field) {
        String s = raw.trim();
        try {
            return new java.math.BigDecimal(s).intValue();
        } catch (Exception e) {
            throw new IllegalArgumentException(field + "应为数字：" + raw);
        }
    }

    private static LocalDate parseDate(String raw) {
        String s = raw.trim();
        if (s.length() >= 10) {
            s = s.substring(0, 10);
        }
        for (DateTimeFormatter f : DATE_FMTS) {
            try {
                return LocalDate.parse(s, f);
            } catch (Exception ignored) {
                // 试下一种格式
            }
        }
        throw new IllegalArgumentException("日期格式应为 yyyy-MM-dd：" + raw);
    }

    private static String normalizeTemplateType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "DAILY";
        }
        String s = raw.trim();
        if ("自定义".equals(s)) {
            return "CUSTOM";
        }
        return dictCode(SchConstants.TEMPLATE_TYPES, s, "周期类型");
    }

    private static String normalizeWeekdays(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String[] cn = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        StringBuilder sb = new StringBuilder();
        for (String part : raw.split("[,，、;；/\\s]+")) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            String num = p;
            for (int i = 0; i < cn.length; i++) {
                if (cn[i].equals(p)) {
                    num = String.valueOf(i + 1);
                }
            }
            int v;
            try {
                v = Integer.parseInt(num);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("星期不合法：" + p + "（填 1-7，1=周一…7=周日）");
            }
            if (v < 1 || v > 7) {
                throw new IllegalArgumentException("星期不合法：" + p + "（填 1-7，1=周一…7=周日）");
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(v);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String msg = t.getMessage();
        return msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg;
    }
}
