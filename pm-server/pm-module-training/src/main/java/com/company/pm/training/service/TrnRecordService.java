package com.company.pm.training.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.request.RecordSaveRequest;
import com.company.pm.training.dto.vo.AttachVo;
import com.company.pm.training.dto.vo.RecordVo;
import com.company.pm.training.entity.TrnAttach;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.entity.TrnRecord;
import com.company.pm.training.mapper.TrnAttachMapper;
import com.company.pm.training.mapper.TrnPlanMapper;
import com.company.pm.training.mapper.TrnRecordMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 培训实施记录：一个计划可以登记多次（分批培训、补训）。
 * 参训人员存成 JSON，同时回写人数，列表统计不必每次解析 JSON。
 */
@Service
public class TrnRecordService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final TrnRecordMapper recordMapper;
    private final TrnPlanMapper planMapper;
    private final TrnAttachMapper attachMapper;
    private final TrnAttachService attachService;

    public TrnRecordService(TrnRecordMapper recordMapper, TrnPlanMapper planMapper,
                            TrnAttachMapper attachMapper, TrnAttachService attachService) {
        this.recordMapper = recordMapper;
        this.planMapper = planMapper;
        this.attachMapper = attachMapper;
        this.attachService = attachService;
    }

    public List<RecordVo> listByPlan(Long planId) {
        TrnPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        List<TrnRecord> records = recordMapper.selectList(new LambdaQueryWrapper<TrnRecord>()
                .eq(TrnRecord::getPlanId, planId)
                .orderByDesc(TrnRecord::getActualDate).orderByDesc(TrnRecord::getId));
        if (records.isEmpty()) {
            return List.of();
        }
        List<Long> ids = records.stream().map(TrnRecord::getId).collect(Collectors.toList());
        Map<Long, List<AttachVo>> attachMap = attachService.mapByRecords(ids);
        List<RecordVo> vos = new ArrayList<>();
        for (TrnRecord r : records) {
            RecordVo vo = toVo(r);
            vo.setPlanTopic(plan.getTopic());
            vo.setAttachments(attachMap.getOrDefault(r.getId(), List.of()));
            vos.add(vo);
        }
        return vos;
    }

    @Transactional
    public Long create(Long planId, RecordSaveRequest req) {
        TrnPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能再登记实施记录");
        }
        TrnRecord r = new TrnRecord();
        r.setPlanId(planId);
        apply(r, req);
        recordMapper.insert(r);
        AuditContext.setTargetId(r.getId());
        return r.getId();
    }

    @Transactional
    public void update(Long id, RecordSaveRequest req) {
        TrnRecord r = getEntity(id);
        assertPlanOpen(r.getPlanId(), "修改实施记录");
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(r), 4000));
        AuditContext.setTargetId(id);
        apply(r, req);
        recordMapper.updateById(r);
    }

    @Transactional
    public void delete(Long id) {
        TrnRecord r = getEntity(id);
        assertPlanOpen(r.getPlanId(), "删除实施记录");
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(r), 4000));
        AuditContext.setTargetId(id);
        // 记录级材料（签到表、照片）一并逻辑删除
        attachMapper.delete(new LambdaQueryWrapper<TrnAttach>()
                .eq(TrnAttach::getOwnerType, TrnConstants.OWNER_RECORD)
                .eq(TrnAttach::getOwnerId, id));
        recordMapper.deleteById(id);
    }

    /** 已关闭计划只读：记录不能增改删 */
    private void assertPlanOpen(Long planId, String action) {
        TrnPlan plan = planId == null ? null : planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能" + action);
        }
    }

    public TrnRecord getEntity(Long id) {
        TrnRecord r = recordMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("实施记录不存在或已删除");
        }
        // 数据范围按所属计划判定（D-G）：看不到计划就一律按记录不存在处理
        if (r.getPlanId() == null || planMapper.selectById(r.getPlanId()) == null) {
            throw BizException.notFound("实施记录不存在或已删除");
        }
        return r;
    }

    // ---------------------------------------------------------------- 内部

    private void apply(TrnRecord r, RecordSaveRequest req) {
        r.setActualDate(req.getActualDate());
        List<RecordSaveRequest.Attendee> list = req.getAttendees() == null ? List.of()
                : req.getAttendees().stream()
                .filter(a -> a != null && StringUtils.hasText(a.getName()))
                .peek(a -> a.setName(a.getName().trim()))
                .collect(Collectors.toList());
        // 全员培训也就一两百人，超过 500 基本是粘贴串行了，直接挡掉比存进去更难排查
        if (list.size() > 500) {
            throw BizException.param("参训人员最多 500 人，请检查是否粘贴时串行");
        }
        r.setAttendeeJson(list.isEmpty() ? "[]" : JsonUtils.toJson(list));
        r.setAttendeeCount(list.size());
        r.setSummary(req.getSummary());
    }

    public RecordVo toVo(TrnRecord r) {
        RecordVo vo = new RecordVo();
        vo.setId(r.getId());
        vo.setPlanId(r.getPlanId());
        vo.setActualDate(r.getActualDate());
        vo.setAttendeeCount(r.getAttendeeCount());
        vo.setSummary(r.getSummary());
        vo.setAttendees(parseAttendees(r.getAttendeeJson()));
        return vo;
    }

    private List<RecordSaveRequest.Attendee> parseAttendees(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<RecordSaveRequest.Attendee>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }
}
