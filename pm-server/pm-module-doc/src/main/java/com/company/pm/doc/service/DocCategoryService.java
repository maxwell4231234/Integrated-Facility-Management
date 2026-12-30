package com.company.pm.doc.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.request.DocCategorySaveRequest;
import com.company.pm.doc.dto.vo.DocCategoryVo;
import com.company.pm.doc.dto.vo.DocDashboardVo;
import com.company.pm.doc.entity.DocCategory;
import com.company.pm.doc.entity.DocFile;
import com.company.pm.doc.mapper.DocCategoryMapper;
import com.company.pm.doc.mapper.DocFileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 文件管理-文件类别（可自定义）。
 * 口径：
 * - 内置 GUIDE/RULE/EMERGENCY 由迁移脚本/ schema-h2 种子落库，编码沿用旧值，旧文件零迁移；
 * - 新类别编码自动生成 CAT-%04d（SeqService 单调递增，不复用）；名称唯一（未删范围，服务层校验）；
 * - 被文件引用（含已作废、未删除）的类别禁止删除，引导改为停用；
 * - 停用后不可新选，但历史文件的类别名仍正常显示（labelMap 含停用）。
 */
@Service
public class DocCategoryService {

    private final DocCategoryMapper categoryMapper;
    private final DocFileMapper fileMapper;
    private final SeqService seqService;

    public DocCategoryService(DocCategoryMapper categoryMapper, DocFileMapper fileMapper, SeqService seqService) {
        this.categoryMapper = categoryMapper;
        this.fileMapper = fileMapper;
        this.seqService = seqService;
    }

    // ---------------------------------------------------------------- 查询

    /** 类别列表；all=true 含停用（类别管理弹窗），否则仅启用（文件表单下拉） */
    public List<DocCategoryVo> list(boolean all) {
        LambdaQueryWrapper<DocCategory> w = new LambdaQueryWrapper<>();
        if (!all) {
            w.eq(DocCategory::getActive, 1);
        }
        w.orderByAsc(DocCategory::getSortNo).orderByAsc(DocCategory::getId);
        List<DocCategory> list = categoryMapper.selectList(w);
        Map<String, Long> used = usedCounts();
        return list.stream()
                .map(c -> toVo(c, used.getOrDefault(c.getCode(), 0L)))
                .collect(Collectors.toList());
    }

    /** 前端下拉选项：[{value, label}]，仅启用 */
    public List<Map<String, Object>> options() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (DocCategoryVo c : list(false)) {
            out.add(Map.of("value", c.getCode(), "label", c.getName()));
        }
        return out;
    }

    /** 编码 -> 名称（含停用，不含已删）；列表/详情展示用 */
    public Map<String, String> labelMap() {
        Map<String, String> map = new LinkedHashMap<>();
        for (DocCategory c : categoryMapper.selectList(new LambdaQueryWrapper<DocCategory>()
                .orderByAsc(DocCategory::getSortNo).orderByAsc(DocCategory::getId))) {
            map.put(c.getCode(), c.getName());
        }
        return map;
    }

    /** 类别名：查表，回退内置文案，最后回退编码（兼容类别被删的脏数据） */
    public String labelOf(String code, Map<String, String> labels) {
        if (code == null) {
            return "";
        }
        if (labels != null && labels.containsKey(code)) {
            return labels.get(code);
        }
        return DocConstants.CATEGORIES.getOrDefault(code, code);
    }

    public DocCategory getEntity(Long id) {
        DocCategory c = id == null ? null : categoryMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("类别不存在或已删除");
        }
        return c;
    }

    /** 校验类别存在且启用（新建/编辑文件用） */
    public DocCategory requireUsable(String code) {
        if (!StringUtils.hasText(code)) {
            throw BizException.param("请选择文件类别");
        }
        String c = code.trim();
        DocCategory cat = categoryMapper.selectOne(new LambdaQueryWrapper<DocCategory>()
                .eq(DocCategory::getCode, c).last("LIMIT 1"));
        if (cat == null || cat.getActive() == null || cat.getActive() != 1) {
            throw BizException.param("文件类别不存在或已停用：" + code);
        }
        return cat;
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(DocCategorySaveRequest req) {
        String name = normalizeName(req.getName());
        checkNameUnique(name, null);
        DocCategory c = new DocCategory();
        c.setCode(nextCode());
        c.setName(name);
        c.setSortNo(req.getSortNo() == null ? 100 : req.getSortNo());
        c.setActive(req.getActive() == null || req.getActive() != 0 ? 1 : 0);
        c.setRemark(trimToNull(req.getRemark()));
        categoryMapper.insert(c);
        AuditContext.setTargetId(c.getId());
        AuditContext.setAfter(snapshot(c));
        return c.getId();
    }

    @Transactional
    public void update(Long id, DocCategorySaveRequest req) {
        DocCategory c = getEntity(id);
        String name = normalizeName(req.getName());
        checkNameUnique(name, id);
        AuditContext.setBefore(snapshot(c));
        AuditContext.setTargetId(id);
        c.setName(name);
        if (req.getSortNo() != null) {
            c.setSortNo(req.getSortNo());
        }
        if (req.getActive() != null) {
            c.setActive(req.getActive() == 0 ? 0 : 1);
        }
        c.setRemark(trimToNull(req.getRemark()));
        RowGuard.updated(categoryMapper.updateById(c), "类别已被他人修改，请刷新后重试");
        AuditContext.setAfter(snapshot(c));
    }

    @Transactional
    public void delete(Long id) {
        DocCategory c = getEntity(id);
        long used = fileMapper.selectCount(new LambdaQueryWrapper<DocFile>()
                .eq(DocFile::getCategory, c.getCode()));
        if (used > 0) {
            throw BizException.conflict("该类别已被 " + used + " 份文件使用，请改为停用");
        }
        AuditContext.setBefore(snapshot(c));
        AuditContext.setTargetId(id);
        categoryMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 内部

    /** CAT-%04d，单调递增不复用；极端情况（序列被脏占用）向后跳号 */
    private String nextCode() {
        for (int i = 0; i < 50; i++) {
            long seq = seqService.next("doc_category_code", LocalDate.of(2020, 1, 1));
            String code = String.format("CAT-%04d", seq);
            if (categoryMapper.countByCode(code) == 0) {
                return code;
            }
        }
        throw BizException.conflict("类别编码生成失败，请重试");
    }

    private Map<String, Long> usedCounts() {
        Map<String, Long> map = new HashMap<>();
        for (DocDashboardVo.CategoryStat cs : fileMapper.selectCategoryCounts()) {
            if (cs.getCode() != null) {
                map.put(cs.getCode(), cs.getCount());
            }
        }
        return map;
    }

    private void checkNameUnique(String name, Long excludeId) {
        LambdaQueryWrapper<DocCategory> w = new LambdaQueryWrapper<DocCategory>()
                .eq(DocCategory::getName, name);
        if (excludeId != null) {
            w.ne(DocCategory::getId, excludeId);
        }
        if (categoryMapper.selectCount(w) > 0) {
            throw BizException.conflict("已存在同名类别「" + name + "」");
        }
    }

    private String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (!StringUtils.hasText(name)) {
            throw BizException.param("类别名称不能为空");
        }
        if (name.length() > 32) {
            throw BizException.param("类别名称最多 32 字");
        }
        return name;
    }

    private DocCategoryVo toVo(DocCategory c, long usedCount) {
        DocCategoryVo vo = new DocCategoryVo();
        vo.setId(c.getId());
        vo.setCode(c.getCode());
        vo.setName(c.getName());
        vo.setSortNo(c.getSortNo());
        vo.setActive(c.getActive() == null ? 1 : c.getActive());
        vo.setRemark(c.getRemark());
        vo.setUsedCount(usedCount);
        return vo;
    }

    private Map<String, Object> snapshotMap(DocCategory c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("code", c.getCode());
        m.put("name", c.getName());
        m.put("sortNo", c.getSortNo());
        m.put("active", c.getActive());
        return m;
    }

    private String snapshot(DocCategory c) {
        return JsonUtils.toJsonQuietly(snapshotMap(c), 2000);
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
