package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsItemQuery;
import com.company.pm.inspection.dto.request.InsItemSaveRequest;
import com.company.pm.inspection.dto.vo.InsItemVo;
import com.company.pm.inspection.entity.InsItem;
import com.company.pm.inspection.mapper.InsItemMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 点检项目库。
 *
 * <p>两条硬规则：
 * <ol>
 *   <li>编码唯一，留空自动生成 {@code IP-0001}（序列 {@code ins_item_code}，不按日归零）</li>
 *   <li>停用不阻断历史模板 —— 已发布模板里存的是快照，
 *       停用只影响「以后新建模板时还能不能选到」，所以这里给引用条数提示、不硬拦</li>
 * </ol>
 */
@Service
public class InsItemService {

    private final InsItemMapper itemMapper;
    private final SeqService seqService;
    /** 引用计数要跨模板版本 join，用只读裸 SQL（同 SupSupplierService 的做法） */
    private final JdbcTemplate jdbcTemplate;

    public InsItemService(InsItemMapper itemMapper, SeqService seqService, JdbcTemplate jdbcTemplate) {
        this.itemMapper = itemMapper;
        this.seqService = seqService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public PageResult<InsItemVo> page(InsItemQuery q) {
        LambdaQueryWrapper<InsItem> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsItem::getCode, kw).or().like(InsItem::getName, kw));
        }
        w.eq(StringUtils.hasText(q.getItemType()), InsItem::getItemType, q.getItemType());
        w.eq(q.getActive() != null, InsItem::getActive, q.getActive());
        w.orderByAsc(InsItem::getSortNo).orderByAsc(InsItem::getCode);

        Page<InsItem> p = itemMapper.selectPage(q.toPage(), w);
        List<InsItemVo> vos = p.getRecords().stream().map(InsItemVo::of).collect(Collectors.toList());
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 下拉用：启用的项目，按排序号 */
    public List<InsItemVo> options(String itemType) {
        List<InsItem> list = itemMapper.selectList(new LambdaQueryWrapper<InsItem>()
                .eq(InsItem::getActive, 1)
                .eq(StringUtils.hasText(itemType), InsItem::getItemType, itemType)
                .orderByAsc(InsItem::getSortNo).orderByAsc(InsItem::getCode));
        return list.stream().map(InsItemVo::of).collect(Collectors.toList());
    }

    public InsItemVo detail(Long id) {
        InsItemVo v = InsItemVo.of(requireItem(id));
        v.setRefCount(refCount(id, false));
        return v;
    }

    @Transactional
    public Long create(InsItemSaveRequest req) {
        String code = StringUtils.hasText(req.getCode())
                ? req.getCode().trim()
                : String.format("IP-%04d", seqService.next("ins_item_code", LocalDate.of(2020, 1, 1)));
        checkCodeUnique(code, null);
        validate(req);

        InsItem item = new InsItem();
        apply(item, req, code);
        itemMapper.insert(item);
        return item.getId();
    }

    @Transactional
    public void update(Long id, InsItemSaveRequest req) {
        InsItem item = requireItem(id);
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim() : item.getCode();
        checkCodeUnique(code, id);
        validate(req);
        apply(item, req, code);
        itemMapper.updateById(item);
    }

    /**
     * 停用：返回仍引用它的「已发布版本」条数，前端提示「已发布模板里的快照不受影响」。
     * 不阻断 —— 停用是标准维护的常规动作，阻断会逼着人去改历史版本，那才是破坏追溯。
     */
    @Transactional
    public int disable(Long id) {
        InsItem item = requireItem(id);
        item.setActive(0);
        itemMapper.updateById(item);
        return refCount(id, true);
    }

    @Transactional
    public void enable(Long id) {
        InsItem item = requireItem(id);
        item.setActive(1);
        itemMapper.updateById(item);
    }

    /** 删除：只要还被任何模板版本引用就拒绝，避免模板里出现「来源不存在」的孤儿 */
    @Transactional
    public void delete(Long id) {
        requireItem(id);
        int refs = refCount(id, false);
        if (refs > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID,
                    "该项目被 " + refs + " 个模板版本引用，不能删除；可改为停用");
        }
        itemMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 内部

    private InsItem requireItem(Long id) {
        InsItem item = itemMapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("点检项目不存在：" + id);
        }
        return item;
    }

    private void checkCodeUnique(String code, Long selfId) {
        Long cnt = itemMapper.selectCount(new LambdaQueryWrapper<InsItem>()
                .eq(InsItem::getCode, code)
                .ne(selfId != null, InsItem::getId, selfId));
        if (cnt != null && cnt > 0) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目编码已存在：" + code);
        }
    }

    /** 字段级校验：类型合法、区间不倒挂、选项至少一个合格项 */
    private void validate(InsItemSaveRequest req) {
        if (!InsConstants.isItemType(req.getItemType())) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "项目类型不合法：" + req.getItemType());
        }
        String judge = StringUtils.hasText(req.getJudgeType()) ? req.getJudgeType() : InsConstants.JUDGE_NORMAL;
        if (!InsConstants.isJudgeType(judge)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "判定方式不合法：" + judge);
        }
        if (InsConstants.ITEM_NUMBER.equals(req.getItemType())) {
            if (InsConstants.JUDGE_RANGE.equals(judge)) {
                if (req.getMinVal() == null || req.getMaxVal() == null) {
                    throw new BizException(InsConstants.ERR_PARAM_INVALID, "数值区间判定必须同时填上限和下限");
                }
                if (req.getMinVal().compareTo(req.getMaxVal()) > 0) {
                    throw new BizException(InsConstants.ERR_PARAM_INVALID, "下限不能大于上限");
                }
            }
        }
        if (InsConstants.ITEM_SINGLE.equals(req.getItemType())
                || InsConstants.ITEM_MULTI.equals(req.getItemType())) {
            if (InsConstants.JUDGE_OPTION.equals(judge)) {
                boolean anyOk = req.getOptions() != null && req.getOptions().stream()
                        .anyMatch(o -> Boolean.TRUE.equals(o.getOk()));
                if (!anyOk) {
                    throw new BizException(InsConstants.ERR_PARAM_INVALID, "选项判定至少要有一个合格项");
                }
            }
            if (req.getOptions() == null || req.getOptions().isEmpty()) {
                throw new BizException(InsConstants.ERR_PARAM_INVALID, "单选/多选必须配置选项");
            }
        }
    }

    private void apply(InsItem item, InsItemSaveRequest req, String code) {
        item.setCode(code);
        item.setName(req.getName().trim());
        item.setItemType(req.getItemType());
        item.setJudgeType(StringUtils.hasText(req.getJudgeType()) ? req.getJudgeType() : InsConstants.JUDGE_NORMAL);
        item.setUnit(req.getUnit());
        item.setNumPrecision(req.getNumPrecision() == null ? 0 : req.getNumPrecision());
        item.setMinVal(req.getMinVal());
        item.setMaxVal(req.getMaxVal());
        item.setOptionsJson(req.getOptions() == null ? null : JsonUtils.toJson(req.getOptions()));
        item.setRequired(req.getRequired() == null ? 1 : req.getRequired());
        item.setPhotoRequired(req.getPhotoRequired() == null ? 0 : req.getPhotoRequired());
        item.setRefImage(req.getRefImage());
        item.setSortNo(req.getSortNo() == null ? 100 : req.getSortNo());
        item.setActive(req.getActive() == null ? 1 : req.getActive());
        item.setRemark(req.getRemark());
    }

    /**
     * 引用次数：@param publishedOnly 只算已发布版本（停用提示用），否则算全部版本（删除校验用）
     */
    private int refCount(Long itemId, boolean publishedOnly) {
        String sql = "SELECT COUNT(*) FROM ins_tpl_item i JOIN ins_tpl_ver v ON v.id = i.ver_id"
                + " WHERE i.deleted = 0 AND v.deleted = 0 AND i.src_item_id = ?"
                + (publishedOnly ? " AND v.status = 'PUBLISHED'" : "");
        Integer n = jdbcTemplate.queryForObject(sql, Integer.class, itemId);
        return n == null ? 0 : n;
    }

    /** 供模板编排页展示「阈值摘要」，避免前端自己拼 */
    public static String rangeText(BigDecimal min, BigDecimal max, String unit) {
        if (min == null && max == null) {
            return "";
        }
        String u = unit == null ? "" : unit;
        if (min != null && max != null) {
            return min.stripTrailingZeros().toPlainString() + " ~ " + max.stripTrailingZeros().toPlainString() + u;
        }
        return min != null
                ? "≥ " + min.stripTrailingZeros().toPlainString() + u
                : "≤ " + max.stripTrailingZeros().toPlainString() + u;
    }
}
