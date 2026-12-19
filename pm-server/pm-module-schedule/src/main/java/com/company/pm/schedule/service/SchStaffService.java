package com.company.pm.schedule.service;

import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.schedule.dto.request.StaffSaveRequest;
import com.company.pm.schedule.dto.vo.StaffVo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.schedule.entity.SchPost;
import com.company.pm.schedule.entity.SchSchedule;
import com.company.pm.schedule.entity.SchStaff;
import com.company.pm.schedule.mapper.SchPostMapper;
import com.company.pm.schedule.mapper.SchScheduleMapper;
import com.company.pm.schedule.mapper.SchStaffMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 排班人员。请假日期存成逗号分隔文本，排班时据此跳过。 */
@Service
public class SchStaffService {

    private final SchStaffMapper staffMapper;
    private final SchPostMapper postMapper;
    private final SchScheduleMapper scheduleMapper;

    public SchStaffService(SchStaffMapper staffMapper, SchPostMapper postMapper,
                           SchScheduleMapper scheduleMapper) {
        this.staffMapper = staffMapper;
        this.postMapper = postMapper;
        this.scheduleMapper = scheduleMapper;
    }

    public List<StaffVo> list(Long postId, String keyword, Integer active) {
        LambdaQueryWrapper<SchStaff> w = new LambdaQueryWrapper<SchStaff>()
                .eq(postId != null, SchStaff::getPostId, postId)
                .eq(active != null, SchStaff::getActive, active)
                .orderByAsc(SchStaff::getSortNo).orderByAsc(SchStaff::getId);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like(SchStaff::getName, kw).or().like(SchStaff::getSkills, kw)
                    .or().like(SchStaff::getPhone, kw));
        }
        return toVos(staffMapper.selectList(w));
    }

    public List<StaffVo> toVos(List<SchStaff> staffs) {
        Map<Long, String> postNames = new HashMap<>();
        for (SchPost p : postMapper.selectList(null)) {
            postNames.put(p.getId(), p.getName());
        }
        List<StaffVo> vos = new ArrayList<>();
        for (SchStaff s : staffs) {
            StaffVo vo = new StaffVo();
            vo.setId(s.getId());
            vo.setName(s.getName());
            vo.setPostId(s.getPostId());
            vo.setPostName(postNames.getOrDefault(s.getPostId(), "-"));
            vo.setPhone(s.getPhone());
            vo.setSkills(s.getSkills());
            vo.setAvailableTime(s.getAvailableTime());
            vo.setLeaveDates(s.getLeaveDates());
            vo.setLeaveCount(countLeave(s.getLeaveDates()));
            vo.setSortNo(s.getSortNo());
            vo.setActive(s.getActive());
            vo.setRemark(s.getRemark());
            vos.add(vo);
        }
        return vos;
    }

    private int countLeave(String leaveDates) {
        if (!StringUtils.hasText(leaveDates)) {
            return 0;
        }
        int n = 0;
        for (String part : leaveDates.split("[,，;；\\s]+")) {
            if (!part.isBlank()) {
                n++;
            }
        }
        return n;
    }

    public SchStaff getEntity(Long id) {
        SchStaff s = staffMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("人员不存在或已删除");
        }
        return s;
    }

    @Transactional
    public Long create(StaffSaveRequest req) {
        checkPost(req.getPostId());
        SchStaff s = new SchStaff();
        apply(s, req);
        staffMapper.insert(s);
        AuditContext.setTargetId(s.getId());
        return s.getId();
    }

    @Transactional
    public void update(Long id, StaffSaveRequest req) {
        SchStaff s = getEntity(id);
        checkPost(req.getPostId());
        Long oldPostId = s.getPostId();
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(s)).get(0), 2000));
        AuditContext.setTargetId(id);
        apply(s, req);
        RowGuard.updated(staffMapper.updateById(s), "人员已被他人修改，请刷新后重试");
        // 调岗：同步当前月及以后月份排布的岗位归属，历史月份保持不变
        if (!Objects.equals(oldPostId, s.getPostId()) && s.getPostId() != null) {
            LocalDate now = LocalDate.now();
            scheduleMapper.updatePostFromMonth(s.getId(), s.getPostId(), now.getYear(), now.getMonthValue());
        }
        AuditContext.setAfter(JsonUtils.toJsonQuietly(toVos(List.of(s)).get(0), 2000));
    }

    @Transactional
    public void delete(Long id) {
        getEntity(id);
        LocalDate now = LocalDate.now();
        int curYear = now.getYear();
        int curMonth = now.getMonthValue();
        Long scheduleCount = scheduleMapper.selectCount(new LambdaQueryWrapper<SchSchedule>()
                .eq(SchSchedule::getStaffId, id)
                .and(w -> w.gt(SchSchedule::getYear, curYear)
                        .or(x -> x.eq(SchSchedule::getYear, curYear).ge(SchSchedule::getMonth, curMonth))));
        if (scheduleCount != null && scheduleCount > 0) {
            throw BizException.conflict("该人员仍有排班，请先替换/清空排班");
        }
        AuditContext.setTargetId(id);
        staffMapper.deleteById(id);
    }

    private void checkPost(Long postId) {
        if (postId == null) {
            throw BizException.param("请选择所属岗位");
        }
        if (postMapper.selectById(postId) == null) {
            throw BizException.param("所属岗位不存在或已删除");
        }
    }

    private void apply(SchStaff s, StaffSaveRequest req) {
        s.setName(req.getName().trim());
        s.setPostId(req.getPostId());
        s.setPhone(req.getPhone());
        s.setSkills(req.getSkills());
        s.setAvailableTime(req.getAvailableTime());
        s.setLeaveDates(normalizeLeave(req.getLeaveDates()));
        s.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        s.setActive(req.getActive() == null ? 1 : req.getActive());
        s.setRemark(req.getRemark());
    }

    /** 请假日期去空格、去重复、统一成逗号分隔 */
    private String normalizeLeave(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (String part : text.split("[,，;；\\s]+")) {
            String v = part.trim();
            if (!v.isEmpty() && !parts.contains(v)) {
                parts.add(v);
            }
        }
        return parts.isEmpty() ? null : String.join(",", parts);
    }
}
