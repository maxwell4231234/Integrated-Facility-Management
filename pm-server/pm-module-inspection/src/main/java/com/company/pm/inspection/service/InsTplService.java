package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsTplQuery;
import com.company.pm.inspection.dto.request.InsTplItemSaveRequest;
import com.company.pm.inspection.dto.request.InsTplPublishRequest;
import com.company.pm.inspection.dto.request.InsTplSaveRequest;
import com.company.pm.inspection.dto.vo.InsTplItemVo;
import com.company.pm.inspection.dto.vo.InsTplVerVo;
import com.company.pm.inspection.dto.vo.InsTplVo;
import com.company.pm.inspection.entity.InsTpl;
import com.company.pm.inspection.entity.InsTplItem;
import com.company.pm.inspection.entity.InsTplVer;
import com.company.pm.inspection.mapper.InsTplItemMapper;
import com.company.pm.inspection.mapper.InsTplMapper;
import com.company.pm.inspection.mapper.InsTplVerMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 点检模板与版本。
 *
 * <p>三条硬规则（也是验收断言 1~3 的全部内容）：
 * <ol>
 *   <li>新建模板自动带一个 v1 草稿，模板本身只是壳</li>
 *   <li>发布后的版本<b>只读</b>：改一个字都要另存 vN+1（{@link #createVersion}）</li>
 *   <li>生效时间默认<b>次日 00:00</b>，任务取版本按 {@code effective_from <= now}，
 *       不看 {@code current_ver_id} —— 否则「明天生效」的新版本今天就把任务带偏</li>
 * </ol>
 *
 * <p>版本内项目是 <b>快照</b>：项目库改名/改阈值不会回头改历史版本，
 * 历史记录才能一直对得上当时的判定口径。
 */
@Service
public class InsTplService {

    private final InsTplMapper tplMapper;
    private final InsTplVerMapper verMapper;
    private final InsTplItemMapper tplItemMapper;
    private final SeqService seqService;
    /** 删除保护：任务按版本号引用模板，查一下有没有存量任务 */
    private final JdbcTemplate jdbcTemplate;

    public InsTplService(InsTplMapper tplMapper,
                         InsTplVerMapper verMapper,
                         InsTplItemMapper tplItemMapper,
                         SeqService seqService,
                         JdbcTemplate jdbcTemplate) {
        this.tplMapper = tplMapper;
        this.verMapper = verMapper;
        this.tplItemMapper = tplItemMapper;
        this.seqService = seqService;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- 模板壳

    public PageResult<InsTplVo> page(InsTplQuery q) {
        LambdaQueryWrapper<InsTpl> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsTpl::getCode, kw).or().like(InsTpl::getName, kw));
        }
        w.eq(StringUtils.hasText(q.getStatus()), InsTpl::getStatus, q.getStatus());
        w.orderByAsc(InsTpl::getCode);

        Page<InsTpl> p = tplMapper.selectPage(q.toPage(), w);
        List<InsTplVo> vos = p.getRecords().stream().map(InsTplVo::of).collect(Collectors.toList());
        for (InsTplVo v : vos) {
            fillVersionSummary(v);
        }
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 下拉用：有已发布版本的模板 */
    public List<InsTplVo> options() {
        List<InsTpl> list = tplMapper.selectList(new LambdaQueryWrapper<InsTpl>()
                .eq(InsTpl::getStatus, InsConstants.TPL_PUBLISHED)
                .orderByAsc(InsTpl::getCode));
        List<InsTplVo> vos = list.stream().map(InsTplVo::of).collect(Collectors.toList());
        vos.forEach(this::fillVersionSummary);
        return vos.stream().filter(v -> v.getPublishedVerNo() != null).collect(Collectors.toList());
    }

    public InsTplVo detail(Long id) {
        InsTpl t = requireTpl(id);
        InsTplVo v = InsTplVo.of(t);
        fillVersionSummary(v);
        return v;
    }

    @Transactional
    public Long create(InsTplSaveRequest req) {
        String code = StringUtils.hasText(req.getCode())
                ? req.getCode().trim()
                : String.format("TPL-%03d", seqService.next("ins_tpl_code", LocalDate.of(2020, 1, 1)));
        checkCodeUnique(code, null);

        InsTpl t = new InsTpl();
        t.setCode(code);
        t.setName(req.getName().trim());
        t.setStatus(InsConstants.TPL_DRAFT);
        t.setRemark(req.getRemark());
        tplMapper.insert(t);

        // 新模板直接给一个 v1 草稿，用户点进来就能编，不用先「新建版本」再编
        InsTplVer v = new InsTplVer();
        v.setTplId(t.getId());
        v.setVerNo(1);
        v.setStatus(InsConstants.TPL_DRAFT);
        verMapper.insert(v);
        return t.getId();
    }

    @Transactional
    public void update(Long id, InsTplSaveRequest req) {
        InsTpl t = requireTpl(id);
        if (InsConstants.TPL_ARCHIVED.equals(t.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_VER_ARCHIVED, "模板已归档，不可修改");
        }
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim() : t.getCode();
        checkCodeUnique(code, id);
        t.setCode(code);
        t.setName(req.getName().trim());
        t.setRemark(req.getRemark());
        tplMapper.updateById(t);
    }

    /** 删除：只要发布过（或已有任务引用）就不许删，历史口径不能凭空消失 */
    @Transactional
    public void delete(Long id) {
        requireTpl(id);
        Long published = verMapper.selectCount(new LambdaQueryWrapper<InsTplVer>()
                .eq(InsTplVer::getTplId, id)
                .eq(InsTplVer::getStatus, InsConstants.TPL_PUBLISHED));
        if (published != null && published > 0) {
            throw new BizException(InsConstants.ERR_TPL_LOCKED, "模板发布过，不能删除；可归档");
        }
        Integer used = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_task t JOIN ins_tpl_ver v ON v.id = t.tpl_ver_id"
                        + " WHERE t.deleted = 0 AND v.tpl_id = ?", Integer.class, id);
        if (used != null && used > 0) {
            throw new BizException(InsConstants.ERR_TPL_LOCKED, "已有 " + used + " 条点检任务引用该模板，不能删除");
        }
        jdbcTemplate.update("DELETE FROM ins_tpl_item WHERE ver_id IN (SELECT id FROM ins_tpl_ver WHERE tpl_id = ?)", id);
        verMapper.delete(new LambdaQueryWrapper<InsTplVer>().eq(InsTplVer::getTplId, id));
        tplMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 版本

    public List<InsTplVerVo> versions(Long tplId) {
        requireTpl(tplId);
        List<InsTplVer> list = verMapper.selectList(new LambdaQueryWrapper<InsTplVer>()
                .eq(InsTplVer::getTplId, tplId)
                .orderByDesc(InsTplVer::getVerNo));
        List<InsTplVerVo> vos = list.stream().map(InsTplVerVo::of).collect(Collectors.toList());
        for (InsTplVerVo vo : vos) {
            Long cnt = tplItemMapper.selectCount(new LambdaQueryWrapper<InsTplItem>()
                    .eq(InsTplItem::getVerId, vo.getId()));
            vo.setItemCount(cnt == null ? 0 : cnt.intValue());
        }
        return vos;
    }

    /**
     * 另存新版本：把「版本号最大的那个版本」的项目整体复制一份，状态 DRAFT。
     * 复制的是快照字段（名称、类型、阈值全都带过来），不只是 id。
     */
    @Transactional
    public Long createVersion(Long tplId) {
        InsTpl t = requireTpl(tplId);
        if (InsConstants.TPL_ARCHIVED.equals(t.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_VER_ARCHIVED, "模板已归档，不能新建版本");
        }
        InsTplVer latest = latestVersion(tplId);
        int nextNo = latest == null ? 1 : latest.getVerNo() + 1;

        InsTplVer v = new InsTplVer();
        v.setTplId(tplId);
        v.setVerNo(nextNo);
        v.setStatus(InsConstants.TPL_DRAFT);
        verMapper.insert(v);

        if (latest != null) {
            List<InsTplItem> src = tplItemMapper.selectList(new LambdaQueryWrapper<InsTplItem>()
                    .eq(InsTplItem::getVerId, latest.getId())
                    .orderByAsc(InsTplItem::getSortNo));
            for (InsTplItem s : src) {
                InsTplItem c = new InsTplItem();
                c.setVerId(v.getId());
                c.setSrcItemId(s.getSrcItemId());
                c.setItemName(s.getItemName());
                c.setItemType(s.getItemType());
                c.setJudgeType(s.getJudgeType());
                c.setUnit(s.getUnit());
                c.setNumPrecision(s.getNumPrecision());
                c.setMinVal(s.getMinVal());
                c.setMaxVal(s.getMaxVal());
                c.setOptionsJson(s.getOptionsJson());
                c.setRequired(s.getRequired());
                c.setPhotoRequired(s.getPhotoRequired());
                c.setRefImage(s.getRefImage());
                c.setGroupName(s.getGroupName());
                c.setSortNo(s.getSortNo());
                tplItemMapper.insert(c);
            }
        }
        return v.getId();
    }

    public List<InsTplItemVo> items(Long verId) {
        requireVersion(verId);
        List<InsTplItem> list = tplItemMapper.selectList(new LambdaQueryWrapper<InsTplItem>()
                .eq(InsTplItem::getVerId, verId)
                .orderByAsc(InsTplItem::getSortNo));
        return list.stream().map(InsTplItemVo::of).collect(Collectors.toList());
    }

    /**
     * 保存版本内容：整体替换。只有草稿能改，已发布/已归档一律拒绝 ——
     * 这是「已发布只读」唯一的落地点，所有修改路径都必须走这里。
     */
    @Transactional
    public void saveItems(Long verId, List<InsTplItemSaveRequest> items) {
        InsTplVer v = requireVersion(verId);
        if (InsConstants.TPL_PUBLISHED.equals(v.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_LOCKED, "版本已发布，不可修改；请另存新版本");
        }
        if (InsConstants.TPL_ARCHIVED.equals(v.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_VER_ARCHIVED, "版本已归档，不可修改");
        }
        List<InsTplItemSaveRequest> list = items == null ? List.of() : items;
        validateItems(list);

        tplItemMapper.delete(new LambdaQueryWrapper<InsTplItem>().eq(InsTplItem::getVerId, verId));
        int sort = 10;
        for (InsTplItemSaveRequest req : list) {
            InsTplItem it = new InsTplItem();
            it.setVerId(verId);
            it.setSrcItemId(req.getSrcItemId());
            it.setItemName(req.getItemName().trim());
            it.setItemType(req.getItemType());
            it.setJudgeType(StringUtils.hasText(req.getJudgeType()) ? req.getJudgeType() : InsConstants.JUDGE_NORMAL);
            it.setUnit(req.getUnit());
            it.setNumPrecision(req.getNumPrecision() == null ? 0 : req.getNumPrecision());
            it.setMinVal(req.getMinVal());
            it.setMaxVal(req.getMaxVal());
            it.setOptionsJson(req.getOptions() == null ? null : JsonUtils.toJson(req.getOptions()));
            it.setRequired(req.getRequired() == null ? 1 : req.getRequired());
            it.setPhotoRequired(req.getPhotoRequired() == null ? 0 : req.getPhotoRequired());
            it.setRefImage(req.getRefImage());
            it.setGroupName(req.getGroupName());
            it.setSortNo(sort);
            tplItemMapper.insert(it);
            sort += 10;
        }
    }

    /** 发布：校验 → 写生效时间 → 版本置 PUBLISHED → 模板指向它 */
    @Transactional
    public void publish(Long verId, InsTplPublishRequest req) {
        InsTplVer v = requireVersion(verId);
        if (InsConstants.TPL_PUBLISHED.equals(v.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_LOCKED, "该版本已发布");
        }
        if (InsConstants.TPL_ARCHIVED.equals(v.getStatus())) {
            throw new BizException(InsConstants.ERR_TPL_VER_ARCHIVED, "该版本已归档");
        }
        List<InsTplItem> items = tplItemMapper.selectList(new LambdaQueryWrapper<InsTplItem>()
                .eq(InsTplItem::getVerId, verId)
                .orderByAsc(InsTplItem::getSortNo));
        if (items.isEmpty()) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "模板至少要有 1 个点检项目才能发布");
        }
        for (InsTplItem it : items) {
            validateItem(it.getItemName(), it.getItemType(), it.getJudgeType(),
                    it.getMinVal(), it.getMaxVal(), it.getOptionsJson());
        }
        InsTpl t = requireTpl(v.getTplId());
        if (!StringUtils.hasText(t.getName())) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "模板名称为空，不能发布");
        }

        LocalDateTime effectiveFrom = req.getEffectiveFrom() == null
                ? LocalDate.now().plusDays(1).atStartOfDay()
                : req.getEffectiveFrom();

        v.setStatus(InsConstants.TPL_PUBLISHED);
        v.setEffectiveFrom(effectiveFrom);
        v.setChangeNote(req.getChangeNote().trim());
        v.setPublishedBy(UserContext.userId());
        v.setPublishedAt(LocalDateTime.now());
        verMapper.updateById(v);

        t.setCurrentVerId(verId);
        t.setStatus(InsConstants.TPL_PUBLISHED);
        tplMapper.updateById(t);
    }

    /** 归档：只影响「以后取版本」，已生成任务指向的版本不受影响 */
    @Transactional
    public void archive(Long verId) {
        InsTplVer v = requireVersion(verId);
        if (!InsConstants.TPL_PUBLISHED.equals(v.getStatus())) {
            throw new BizException(InsConstants.ERR_ISSUE_STATE, "只有已发布的版本才能归档");
        }
        v.setStatus(InsConstants.TPL_ARCHIVED);
        verMapper.updateById(v);

        InsTpl t = requireTpl(v.getTplId());
        if (verId.equals(t.getCurrentVerId())) {
            Long stillPublished = verMapper.selectCount(new LambdaQueryWrapper<InsTplVer>()
                    .eq(InsTplVer::getTplId, t.getId())
                    .eq(InsTplVer::getStatus, InsConstants.TPL_PUBLISHED));
            if (stillPublished == null || stillPublished == 0) {
                t.setStatus(InsConstants.TPL_DRAFT);
                t.setCurrentVerId(null);
                tplMapper.updateById(t);
            }
        }
    }

    /** 任务生成用：取「生效时间已到」的最新发布版本号；没有则返回 null */
    public Long publishedVersionAt(Long tplId, LocalDateTime at) {
        List<InsTplVer> list = verMapper.selectList(new LambdaQueryWrapper<InsTplVer>()
                .eq(InsTplVer::getTplId, tplId)
                .eq(InsTplVer::getStatus, InsConstants.TPL_PUBLISHED)
                .le(InsTplVer::getEffectiveFrom, at)
                .orderByDesc(InsTplVer::getEffectiveFrom)
                .orderByDesc(InsTplVer::getVerNo)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0).getId();
    }

    // ---------------------------------------------------------------- 内部

    private InsTpl requireTpl(Long id) {
        InsTpl t = tplMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("模板不存在：" + id);
        }
        return t;
    }

    private InsTplVer requireVersion(Long id) {
        InsTplVer v = verMapper.selectById(id);
        if (v == null) {
            throw BizException.notFound("模板版本不存在：" + id);
        }
        return v;
    }

    private InsTplVer latestVersion(Long tplId) {
        List<InsTplVer> list = verMapper.selectList(new LambdaQueryWrapper<InsTplVer>()
                .eq(InsTplVer::getTplId, tplId)
                .orderByDesc(InsTplVer::getVerNo)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private void checkCodeUnique(String code, Long selfId) {
        Long cnt = tplMapper.selectCount(new LambdaQueryWrapper<InsTpl>()
                .eq(InsTpl::getCode, code)
                .ne(selfId != null, InsTpl::getId, selfId));
        if (cnt != null && cnt > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "模板编码已存在：" + code);
        }
    }

    private void fillVersionSummary(InsTplVo v) {
        List<InsTplVer> vers = verMapper.selectList(new LambdaQueryWrapper<InsTplVer>()
                .eq(InsTplVer::getTplId, v.getId()));
        v.setVerCount(vers.size());
        vers.stream()
                .filter(x -> InsConstants.TPL_PUBLISHED.equals(x.getStatus()))
                .max((a, b) -> Integer.compare(a.getVerNo(), b.getVerNo()))
                .ifPresent(x -> v.setPublishedVerNo(x.getVerNo()));
        if (v.getCurrentVerId() != null) {
            vers.stream().filter(x -> x.getId().equals(v.getCurrentVerId())).findFirst()
                    .ifPresent(x -> v.setCurrentVerNo(x.getVerNo()));
        }
    }

    private void validateItems(List<InsTplItemSaveRequest> items) {
        for (InsTplItemSaveRequest req : items) {
            if (!StringUtils.hasText(req.getItemName())) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID, "点检项目名称不能为空");
            }
            validateItem(req.getItemName(), req.getItemType(), req.getJudgeType(),
                    req.getMinVal(), req.getMaxVal(),
                    req.getOptions() == null ? null : JsonUtils.toJson(req.getOptions()));
        }
    }

    /** 发布前再校验一次；保存与发布共用同一套口径，避免「能存不能发」的困惑 */
    private void validateItem(String name, String itemType, String judgeType,
                              java.math.BigDecimal min, java.math.BigDecimal max, String optionsJson) {
        if (!StringUtils.hasText(name)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "点检项目名称不能为空");
        }
        if (!InsConstants.isItemType(itemType)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目「" + name + "」类型不合法：" + itemType);
        }
        String judge = StringUtils.hasText(judgeType) ? judgeType : InsConstants.JUDGE_NORMAL;
        if (!InsConstants.isJudgeType(judge)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目「" + name + "」判定方式不合法：" + judge);
        }
        if (InsConstants.ITEM_NUMBER.equals(itemType) && InsConstants.JUDGE_RANGE.equals(judge)) {
            if (min == null || max == null) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目「" + name + "」是数值区间判定，必须填上下限");
            }
            if (min.compareTo(max) > 0) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目「" + name + "」下限大于上限");
            }
        }
        if ((InsConstants.ITEM_SINGLE.equals(itemType) || InsConstants.ITEM_MULTI.equals(itemType))
                && InsConstants.JUDGE_OPTION.equals(judge)) {
            List<Map<String, Object>> opts = JsonUtils.parseList(optionsJson);
            boolean anyOk = opts.stream().anyMatch(o -> Boolean.TRUE.equals(o.get("ok")));
            if (!anyOk) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目「" + name + "」至少要有一个合格选项");
            }
        }
    }
}
