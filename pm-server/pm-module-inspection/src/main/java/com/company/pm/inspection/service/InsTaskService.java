package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.inspection.dto.query.InsTaskQuery;
import com.company.pm.inspection.dto.vo.InsTaskVo;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.mapper.InsTaskMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 点检任务查询。S3-09 会在这里补认领 / 转派 / 作废 / 释放 / 手工任务；
 * 现在只有列表与详情，够做断言 5、6 的核对（按计划筛出实际生成了哪几台设备）。
 */
@Service
public class InsTaskService {

    private final InsTaskMapper taskMapper;
    private final JdbcTemplate jdbcTemplate;

    public InsTaskService(InsTaskMapper taskMapper, JdbcTemplate jdbcTemplate) {
        this.taskMapper = taskMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    public PageResult<InsTaskVo> page(InsTaskQuery q) {
        LambdaQueryWrapper<InsTask> w = new LambdaQueryWrapper<>();
        w.eq(q.getBizDate() != null, InsTask::getBizDate, q.getBizDate());
        w.ge(q.getDateFrom() != null, InsTask::getBizDate, q.getDateFrom());
        w.le(q.getDateTo() != null, InsTask::getBizDate, q.getDateTo());
        w.eq(q.getPlanId() != null, InsTask::getPlanId, q.getPlanId());
        w.eq(StringUtils.hasText(q.getStatus()), InsTask::getStatus, q.getStatus());
        w.eq(StringUtils.hasText(q.getSource()), InsTask::getSource, q.getSource());
        w.eq(StringUtils.hasText(q.getTargetType()), InsTask::getTargetType, q.getTargetType());
        w.eq(q.getTargetId() != null, InsTask::getTargetId, q.getTargetId());
        w.eq(q.getAssigneeId() != null, InsTask::getAssigneeId, q.getAssigneeId());
        w.eq(q.getAssigneeGroupId() != null, InsTask::getAssigneeGroupId, q.getAssigneeGroupId());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsTask::getTaskNo, kw).or().like(InsTask::getTargetName, kw));
        }
        w.orderByAsc(InsTask::getBizDate).orderByAsc(InsTask::getWindowStartAt)
                .orderByAsc(InsTask::getSlot).orderByAsc(InsTask::getId);

        Page<InsTask> p = taskMapper.selectPage(q.toPage(), w);
        List<InsTaskVo> vos = p.getRecords().stream().map(InsTaskVo::of).collect(Collectors.toList());
        fillPlanNames(p.getRecords(), vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public InsTaskVo detail(Long id) {
        InsTask t = taskMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("点检任务不存在：" + id);
        }
        InsTaskVo v = InsTaskVo.of(t);
        fillPlanNames(List.of(t), List.of(v));
        return v;
    }

    /** 某业务日按计划分组的任务数，断言 6 的核对入口 */
    public List<Map<String, Object>> countByPlan(LocalDate bizDate) {
        return jdbcTemplate.queryForList(
                "SELECT plan_id, target_id, COUNT(*) AS c FROM ins_task"
                        + " WHERE deleted = 0 AND biz_date = ? GROUP BY plan_id, target_id"
                        + " ORDER BY plan_id, target_id",
                bizDate);
    }

    private void fillPlanNames(List<InsTask> rows, List<InsTaskVo> vos) {
        List<Long> planIds = rows.stream().map(InsTask::getPlanId)
                .filter(Objects::nonNull).distinct().toList();
        if (planIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = new HashMap<>();
        for (Map<String, Object> r : jdbcTemplate.queryForList(
                "SELECT id, name FROM ins_plan WHERE deleted = 0 AND id IN ("
                        + planIds.stream().map(x -> "?").collect(Collectors.joining(",")) + ")",
                planIds.toArray())) {
            names.put(((Number) r.get("id")).longValue(), (String) r.get("name"));
        }
        for (int i = 0; i < rows.size(); i++) {
            vos.get(i).setPlanName(names.get(rows.get(i).getPlanId()));
        }
    }
}
