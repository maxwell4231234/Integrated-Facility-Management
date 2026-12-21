package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchAssignment;
import com.company.pm.schedule.entity.SchCoverageDemand;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.mapper.SchAssignmentMapper;
import com.company.pm.schedule.mapper.SchCoverageDemandMapper;
import com.company.pm.schedule.mapper.SchShiftTemplateMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** 班次模板（支持多段班、跨天、夜班标记）。 */
@Service
public class SchShiftTemplateService {

    private final SchShiftTemplateMapper mapper;
    private final SchAssignmentMapper assignmentMapper;
    private final SchCoverageDemandMapper coverageMapper;

    public SchShiftTemplateService(SchShiftTemplateMapper mapper, SchAssignmentMapper assignmentMapper,
                                   SchCoverageDemandMapper coverageMapper) {
        this.mapper = mapper;
        this.assignmentMapper = assignmentMapper;
        this.coverageMapper = coverageMapper;
    }

    public List<SchVos.ShiftVo> list(Boolean activeOnly) {
        List<SchShiftTemplate> list = mapper.selectList(new LambdaQueryWrapper<SchShiftTemplate>()
                .eq(Boolean.TRUE.equals(activeOnly), SchShiftTemplate::getActive, 1)
                .orderByAsc(SchShiftTemplate::getSortNo).orderByAsc(SchShiftTemplate::getId));
        List<SchVos.ShiftVo> out = new ArrayList<>();
        for (SchShiftTemplate s : list) {
            out.add(toVo(s));
        }
        return out;
    }

    public SchVos.ShiftVo toVo(SchShiftTemplate s) {
        SchVos.ShiftVo vo = new SchVos.ShiftVo();
        vo.setId(s.getId());
        vo.setName(s.getName());
        vo.setShortName(s.getShortName());
        vo.setStartTime(s.getStartTime());
        vo.setEndTime(s.getEndTime());
        vo.setCrossDay(s.getCrossDay());
        vo.setNight(s.getNight());
        vo.setDurationHours(s.getDurationHours());
        vo.setSegments(s.getSegments());
        vo.setColor(s.getColor());
        vo.setSortNo(s.getSortNo());
        vo.setActive(s.getActive());
        vo.setRemark(s.getRemark());
        vo.setTimeLabel(timeLabel(s));
        return vo;
    }

    public String timeLabel(SchShiftTemplate s) {
        String text;
        if (StringUtils.hasText(s.getSegments())) {
            text = s.getSegments().replace(",", " / ");
        } else if (StringUtils.hasText(s.getStartTime()) && StringUtils.hasText(s.getEndTime())) {
            text = s.getStartTime() + "-" + s.getEndTime();
            if (s.getCrossDay() != null && s.getCrossDay() == 1) {
                text += "（次日）";
            }
        } else {
            text = "";
        }
        if (s.getDurationHours() != null && s.getDurationHours().compareTo(BigDecimal.ZERO) > 0) {
            text += "（" + trimHours(s.getDurationHours()) + "h）";
        }
        return text;
    }

    private String trimHours(BigDecimal h) {
        return h.stripTrailingZeros().toPlainString();
    }

    public SchShiftTemplate getEntity(Long id) {
        SchShiftTemplate s = mapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("班次不存在或已删除");
        }
        return s;
    }

    @Transactional
    public Long create(SchShiftTemplate req) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("班次名称不能为空");
        }
        String name = req.getName().trim();
        checkName(name, null);
        SchShiftTemplate s = new SchShiftTemplate();
        s.setName(name);
        normalize(s, req);
        mapper.insert(s);
        return s.getId();
    }

    @Transactional
    public void update(Long id, SchShiftTemplate req) {
        SchShiftTemplate s = getEntity(id);
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw BizException.param("班次名称不能为空");
        }
        String name = req.getName().trim();
        checkName(name, id);
        s.setName(name);
        normalize(s, req);
        RowGuard.updated(mapper.updateById(s), "班次已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        Long used = assignmentMapper.selectCount(new LambdaQueryWrapper<SchAssignment>().eq(SchAssignment::getShiftId, id));
        if (used != null && used > 0) {
            throw BizException.conflict("已有排班使用该班次，不可删除");
        }
        Long cov = coverageMapper.selectCount(new LambdaQueryWrapper<SchCoverageDemand>()
                .eq(SchCoverageDemand::getShiftTemplateId, id));
        if (cov != null && cov > 0) {
            throw BizException.conflict("覆盖需求仍引用该班次，请先调整覆盖需求");
        }
        RowGuard.deleted(mapper.deletePhysical(id), "班次不存在或已删除");
    }

    private void checkName(String name, Long excludeId) {
        Long cnt = mapper.selectCount(new LambdaQueryWrapper<SchShiftTemplate>()
                .eq(SchShiftTemplate::getName, name)
                .ne(excludeId != null, SchShiftTemplate::getId, excludeId));
        if (cnt != null && cnt > 0) {
            throw BizException.conflict("班次名称已存在：" + name);
        }
    }

    /** 解析多段班/单段班，统一算出首尾时间、跨天、时长与夜班默认值 */
    private void normalize(SchShiftTemplate s, SchShiftTemplate req) {
        int firstStart = Integer.MAX_VALUE;
        int lastEnd = Integer.MIN_VALUE;
        int totalMinutes = 0;
        boolean cross = false;
        StringBuilder normalized = new StringBuilder();
        if (StringUtils.hasText(req.getSegments())) {
            String text = req.getSegments().trim();
            String[] parts = text.split("[,，;；]+");
            int prevEndRaw = -1;
            for (String part : parts) {
                if (!part.isBlank()) {
                    String[] se = splitSegment(part.trim());
                    int a = SchConstants.parseMinutes(se[0]);
                    int b = SchConstants.parseMinutes(se[1]);
                    if (a < 0 || b < 0) {
                        throw BizException.param("多段班时间格式不合法：" + part.trim() + "（应为 HH:mm-HH:mm）");
                    }
                    if (a == b) {
                        throw BizException.param("班次段起止时间不能相同：" + part.trim());
                    }
                    if (prevEndRaw >= 0 && a < prevEndRaw) {
                        throw BizException.param("多段班时间段应按先后顺序且不重叠：" + part.trim());
                    }
                    prevEndRaw = b;
                    int endAbs = b;
                    if (b < a) {
                        endAbs = b + 1440;
                        cross = true;
                    } else if (b == a) {
                        throw BizException.param("班次段起止时间不能相同：" + part.trim());
                    }
                    totalMinutes += (endAbs - a);
                    firstStart = Math.min(firstStart, a);
                    lastEnd = Math.max(lastEnd, endAbs);
                    if (normalized.length() > 0) {
                        normalized.append(",");
                    }
                    normalized.append(SchConstants.formatMinutes(a)).append("-").append(SchConstants.formatMinutes(b));
                }
            }
            if (normalized.length() == 0) {
                throw BizException.param("请填写班次时间段");
            }
            s.setSegments(normalized.toString());
            s.setStartTime(SchConstants.formatMinutes(firstStart));
            s.setEndTime(req.getEndTime() != null && !req.getEndTime().isBlank()
                    ? normalizeTime(req.getEndTime().trim(), "结束时间")
                    : SchConstants.formatMinutes(lastEnd >= 1440 ? lastEnd - 1440 : lastEnd));
        } else {
            if (!StringUtils.hasText(req.getStartTime()) || !StringUtils.hasText(req.getEndTime())) {
                throw BizException.param("请填写班次开始时间与结束时间");
            }
            int a = SchConstants.parseMinutes(req.getStartTime());
            int b = SchConstants.parseMinutes(req.getEndTime());
            if (a < 0 || b < 0) {
                throw BizException.param("班次时间格式不合法（应为 HH:mm）");
            }
            if (a == b && (req.getCrossDay() == null || req.getCrossDay() == 0)) {
                throw BizException.param("班次起止时间不能相同");
            }
            boolean reqCross = req.getCrossDay() != null && req.getCrossDay() == 1;
            cross = reqCross || b < a;
            int endAbs = cross && b <= a ? b + 1440 : b;
            totalMinutes = endAbs - a;
            firstStart = a;
            s.setSegments(null);
            s.setStartTime(SchConstants.formatMinutes(a));
            s.setEndTime(SchConstants.formatMinutes(b));
        }
        s.setCrossDay(cross ? 1 : 0);
        BigDecimal hours = BigDecimal.valueOf(totalMinutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        if (hours.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.param("班次时长必须大于 0");
        }
        s.setDurationHours(hours);
        boolean night;
        if (req.getNight() != null) {
            night = req.getNight() == 1;
        } else {
            int a = firstStart;
            night = cross || a >= 20 * 60 || a < 6 * 60;
        }
        s.setNight(night ? 1 : 0);
        String shortName = StringUtils.hasText(req.getShortName()) ? req.getShortName().trim()
                : (nameShort(s.getName()));
        s.setShortName(shortName.length() > 8 ? shortName.substring(0, 8) : shortName);
        String color = StringUtils.hasText(req.getColor()) ? req.getColor().trim() : null;
        if (color == null) {
            Long count = mapper.selectCount(new LambdaQueryWrapper<SchShiftTemplate>());
            int idx = (int) ((count == null ? 0 : count) % SchConstants.COLORS.length);
            color = SchConstants.COLORS[idx];
        }
        s.setColor(color);
        s.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        s.setActive(req.getActive() == null ? 1 : req.getActive());
        s.setRemark(req.getRemark());
    }

    private String nameShort(String name) {
        if (name == null) {
            return "班";
        }
        return name.length() <= 2 ? name : name.substring(0, 2);
    }

    private String[] splitSegment(String seg) {
        String[] se = seg.split("[-~—–]", 2);
        if (se.length != 2) {
            throw BizException.param("班次时间段格式不合法：" + seg + "（应为 HH:mm-HH:mm）");
        }
        return new String[]{se[0].trim(), se[1].trim()};
    }

    private String normalizeTime(String text, String label) {
        int m = SchConstants.parseMinutes(text);
        if (m < 0) {
            throw BizException.param(label + "格式不合法（应为 HH:mm）");
        }
        return SchConstants.formatMinutes(m);
    }

    /** 供解析使用：某班次模板的分段（相对当天 0 点的分钟区间，跨天 end 可 > 1440） */
    public List<int[]> intervals(SchShiftTemplate s) {
        List<int[]> list = new ArrayList<>();
        if (StringUtils.hasText(s.getSegments())) {
            for (String part : s.getSegments().split("[,，;；]+")) {
                if (part.isBlank()) {
                    continue;
                }
                String[] se = part.split("-", 2);
                if (se.length != 2) {
                    continue;
                }
                int a = SchConstants.parseMinutes(se[0].trim());
                int b = SchConstants.parseMinutes(se[1].trim());
                if (a < 0 || b < 0) {
                    continue;
                }
                if (b <= a) {
                    b += 1440;
                }
                list.add(new int[]{a, b});
            }
        } else {
            int a = SchConstants.parseMinutes(s.getStartTime());
            int b = SchConstants.parseMinutes(s.getEndTime());
            if (a < 0) {
                a = 0;
            }
            if (b < 0) {
                b = a + 480;
            }
            if (b <= a) {
                b += 1440;
            }
            list.add(new int[]{a, b});
        }
        return list;
    }
}
