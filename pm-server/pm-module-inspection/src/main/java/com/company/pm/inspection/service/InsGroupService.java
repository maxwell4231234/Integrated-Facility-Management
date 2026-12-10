package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsBaseQuery;
import com.company.pm.inspection.dto.request.InsGroupSaveRequest;
import com.company.pm.inspection.dto.vo.InsGroupVo;
import com.company.pm.inspection.entity.InsGroup;
import com.company.pm.inspection.entity.InsGroupUser;
import com.company.pm.inspection.mapper.InsGroupMapper;
import com.company.pm.inspection.mapper.InsGroupUserMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 点检分组与成员。
 *
 * <p>成员是「一人可多组」的纯关联表，保存时整体替换（先删后插），
 * 不做增量 diff —— 一组几十人，替换的成本比算差异低，也不会漏删。
 *
 * <p>组长（{@code leader_id}）不是日常派单的接收人，只在「执行人离职/停用」时
 * 作为兜底接收人使用；两者别混。
 */
@Service
public class InsGroupService {

    private final InsGroupMapper groupMapper;
    private final InsGroupUserMapper groupUserMapper;
    private final SeqService seqService;
    /**
     * 仅用于「分组被计划引用时不许删」的只读校验。
     * 计划在 S3 才有业务，但删除保护现在就加上，免得 S3 上线后补丁式返工。
     */
    private final JdbcTemplate jdbcTemplate;

    public InsGroupService(InsGroupMapper groupMapper,
                           InsGroupUserMapper groupUserMapper,
                           SeqService seqService,
                           JdbcTemplate jdbcTemplate) {
        this.groupMapper = groupMapper;
        this.groupUserMapper = groupUserMapper;
        this.seqService = seqService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public PageResult<InsGroupVo> page(InsBaseQuery q) {
        LambdaQueryWrapper<InsGroup> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsGroup::getCode, kw).or().like(InsGroup::getName, kw));
        }
        w.eq(q.getActive() != null, InsGroup::getActive, q.getActive());
        w.orderByAsc(InsGroup::getCode);

        Page<InsGroup> p = groupMapper.selectPage(q.toPage(), w);
        List<InsGroupVo> vos = p.getRecords().stream().map(InsGroupVo::of).collect(Collectors.toList());
        Map<Long, Integer> counts = memberCounts(vos.stream().map(InsGroupVo::getId).toList());
        vos.forEach(v -> v.setMemberCount(counts.getOrDefault(v.getId(), 0)));
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 下拉用：只返回启用的分组 */
    public List<InsGroupVo> options() {
        List<InsGroup> list = groupMapper.selectList(new LambdaQueryWrapper<InsGroup>()
                .eq(InsGroup::getActive, 1)
                .orderByAsc(InsGroup::getCode));
        return list.stream().map(InsGroupVo::of).collect(Collectors.toList());
    }

    /** 详情：带成员 id 与姓名（编辑弹窗回显） */
    public InsGroupVo detail(Long id) {
        InsGroup g = requireGroup(id);
        InsGroupVo v = InsGroupVo.of(g);
        List<InsGroupUser> members = groupUserMapper.selectList(new LambdaQueryWrapper<InsGroupUser>()
                .eq(InsGroupUser::getGroupId, id));
        v.setMemberIds(members.stream().map(InsGroupUser::getUserId).toList());
        v.setMemberNames(userNames(v.getMemberIds()));
        v.setMemberCount(v.getMemberIds().size());
        return v;
    }

    @Transactional
    public Long create(InsGroupSaveRequest req) {
        String code = StringUtils.hasText(req.getCode())
                ? req.getCode().trim()
                : String.format("GRP-%03d", seqService.next("ins_group_code", LocalDate.of(2020, 1, 1)));
        checkCodeUnique(code, null);

        InsGroup g = new InsGroup();
        apply(g, req, code);
        groupMapper.insert(g);
        saveMembers(g.getId(), req.getMemberIds());
        return g.getId();
    }

    @Transactional
    public void update(Long id, InsGroupSaveRequest req) {
        InsGroup g = requireGroup(id);
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim() : g.getCode();
        checkCodeUnique(code, id);
        apply(g, req, code);
        groupMapper.updateById(g);
        // null 表示「不动成员」，空数组表示「清空」
        if (req.getMemberIds() != null) {
            saveMembers(id, req.getMemberIds());
        }
    }

    @Transactional
    public void delete(Long id) {
        requireGroup(id);
        Integer used = jdbcTemplate.queryForObject(
                "SELECT (SELECT COUNT(*) FROM ins_plan WHERE deleted = 0 AND active = 1"
                        + " AND ((assignee_type = 'GROUP' AND assignee_id = ?) OR fallback_group_id = ?))",
                Integer.class, id, id);
        if (used != null && used > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID,
                    "该分组被 " + used + " 条启用中的点检计划引用，先改计划再删");
        }
        groupUserMapper.delete(new LambdaQueryWrapper<InsGroupUser>().eq(InsGroupUser::getGroupId, id));
        groupMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 内部

    private InsGroup requireGroup(Long id) {
        InsGroup g = groupMapper.selectById(id);
        if (g == null) {
            throw BizException.notFound("分组不存在：" + id);
        }
        return g;
    }

    private void checkCodeUnique(String code, Long selfId) {
        Long cnt = groupMapper.selectCount(new LambdaQueryWrapper<InsGroup>()
                .eq(InsGroup::getCode, code)
                .ne(selfId != null, InsGroup::getId, selfId));
        if (cnt != null && cnt > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "分组编码已存在：" + code);
        }
    }

    private void apply(InsGroup g, InsGroupSaveRequest req, String code) {
        g.setCode(code);
        g.setName(req.getName().trim());
        g.setLeaderId(req.getLeaderId());
        g.setLeaderName(req.getLeaderId() == null ? null : userNames(List.of(req.getLeaderId()))
                .stream().findFirst().orElse(null));
        g.setActive(req.getActive() == null ? 1 : req.getActive());
        g.setRemark(req.getRemark());
    }

    private void saveMembers(Long groupId, List<Long> memberIds) {
        groupUserMapper.delete(new LambdaQueryWrapper<InsGroupUser>()
                .eq(InsGroupUser::getGroupId, groupId));
        if (memberIds == null || memberIds.isEmpty()) {
            return;
        }
        for (Long uid : memberIds.stream().filter(java.util.Objects::nonNull).distinct().toList()) {
            InsGroupUser gu = new InsGroupUser();
            gu.setGroupId(groupId);
            gu.setUserId(uid);
            gu.setCreatedAt(java.time.LocalDateTime.now());
            groupUserMapper.insert(gu);
        }
    }

    private Map<Long, Integer> memberCounts(List<Long> groupIds) {
        Map<Long, Integer> out = new HashMap<>();
        if (groupIds.isEmpty()) {
            return out;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT group_id, COUNT(*) AS c FROM ins_group_user WHERE group_id IN ("
                        + groupIds.stream().map(x -> "?").collect(Collectors.joining(","))
                        + ") GROUP BY group_id",
                groupIds.toArray());
        for (Map<String, Object> row : rows) {
            out.put(((Number) row.get("group_id")).longValue(), ((Number) row.get("c")).intValue());
        }
        return out;
    }

    /** 用户姓名：直接读 sys_user（只读，不走 system 模块的 Service 以免反向依赖） */
    private List<String> userNames(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, real_name FROM sys_user WHERE deleted = 0 AND id IN ("
                        + userIds.stream().map(x -> "?").collect(Collectors.joining(","))
                        + ") ORDER BY id",
                userIds.toArray());
        return rows.stream().map(r -> (String) r.get("real_name")).filter(java.util.Objects::nonNull).toList();
    }
}
