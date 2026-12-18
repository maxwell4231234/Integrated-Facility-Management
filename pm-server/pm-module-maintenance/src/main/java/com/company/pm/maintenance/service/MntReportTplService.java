package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.maintenance.dto.request.TplSaveRequest;
import com.company.pm.maintenance.dto.vo.ReportTplVo;
import com.company.pm.maintenance.entity.MntReportTpl;
import com.company.pm.maintenance.entity.MntReportTplCat;
import com.company.pm.maintenance.mapper.MntReportTplCatMapper;
import com.company.pm.maintenance.mapper.MntReportTplMapper;
import com.company.pm.maintenance.support.ReportItemConverter;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 维保报告设备模板：查询、在线编辑（整条提交、按代码差量同步）、恢复内置。
 */
@Service
public class MntReportTplService {

    private final MntReportTplMapper tplMapper;
    private final MntReportTplCatMapper catMapper;

    public MntReportTplService(MntReportTplMapper tplMapper, MntReportTplCatMapper catMapper) {
        this.tplMapper = tplMapper;
        this.catMapper = catMapper;
    }

    /** 全部模板（含类别），按 sort_no、id 排序 */
    public List<ReportTplVo> list() {
        List<MntReportTpl> tpls = tplMapper.selectList(new LambdaQueryWrapper<MntReportTpl>()
                .orderByAsc(MntReportTpl::getSortNo).orderByAsc(MntReportTpl::getId));
        if (tpls.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = tpls.stream().map(MntReportTpl::getId).toList();
        List<MntReportTplCat> cats = catMapper.selectList(new LambdaQueryWrapper<MntReportTplCat>()
                .in(MntReportTplCat::getTplId, ids)
                .orderByAsc(MntReportTplCat::getSortNo).orderByAsc(MntReportTplCat::getId));
        Map<Long, List<MntReportTplCat>> byTpl = cats.stream()
                .collect(Collectors.groupingBy(MntReportTplCat::getTplId, LinkedHashMap::new, Collectors.toList()));

        List<ReportTplVo> out = new ArrayList<>(tpls.size());
        for (MntReportTpl t : tpls) {
            ReportTplVo vo = toVo(t);
            for (MntReportTplCat c : byTpl.getOrDefault(t.getId(), List.of())) {
                vo.getCats().add(toCatVo(c));
            }
            out.add(vo);
        }
        return out;
    }

    public ReportTplVo get(Long id) {
        MntReportTpl t = tplMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("模板不存在");
        }
        ReportTplVo vo = toVo(t);
        catMapper.selectList(new LambdaQueryWrapper<MntReportTplCat>()
                        .eq(MntReportTplCat::getTplId, id)
                        .orderByAsc(MntReportTplCat::getSortNo).orderByAsc(MntReportTplCat::getId))
                .forEach(c -> vo.getCats().add(toCatVo(c)));
        return vo;
    }

    /** 按代码取模板，取不到返回 null（报告可能引用了已删模板，调用方自行兜底） */
    public ReportTplVo getByCode(String sysCode) {
        MntReportTpl t = tplMapper.selectOne(new LambdaQueryWrapper<MntReportTpl>()
                .eq(MntReportTpl::getSysCode, sysCode).last("limit 1"));
        if (t == null) {
            return null;
        }
        // 直接读子表组装，不再走 get(id) 二次查模板（共 2 条 SQL）
        ReportTplVo vo = toVo(t);
        catMapper.selectList(new LambdaQueryWrapper<MntReportTplCat>()
                        .eq(MntReportTplCat::getTplId, t.getId())
                        .orderByAsc(MntReportTplCat::getSortNo).orderByAsc(MntReportTplCat::getId))
                .forEach(c -> vo.getCats().add(toCatVo(c)));
        return vo;
    }

    /** 某模板下某个类别的检查项（一项一行 → List） */
    public List<String> itemsOf(String sysCode, String tplCode) {
        ReportTplVo tpl = getByCode(sysCode);
        if (tpl == null) {
            return List.of();
        }
        for (ReportTplVo.Cat c : tpl.getCats()) {
            if (c.getCatCode().equals(tplCode)) {
                return splitLines(c.getItems());
            }
        }
        return List.of();
    }

    /**
     * 按维保模块系统分类（HVAC/FIRE/...）找默认模板；找不到返回 null（不再拿第一个模板兜底，
     * 否则别的系统的检查项会被误套进报告）。
     */
    public ReportTplVo matchByMntSystem(String mntSystem) {
        if (mntSystem == null || mntSystem.isBlank()) {
            return null;
        }
        for (ReportTplVo v : list()) {
            if (mntSystem.equalsIgnoreCase(v.getMntSystem())) {
                return v;
            }
        }
        return null;
    }

    @Transactional
    public Long save(TplSaveRequest req) {
        String code = req.getSysCode().trim();
        MntReportTpl dup = tplMapper.selectOne(new LambdaQueryWrapper<MntReportTpl>()
                .eq(MntReportTpl::getSysCode, code).last("limit 1"));
        if (dup != null && !dup.getId().equals(req.getId())) {
            throw BizException.conflict("模板代码 " + code + " 已存在");
        }

        MntReportTpl t;
        if (req.getId() == null) {
            t = new MntReportTpl();
            t.setActive(req.getActive() == null ? 1 : req.getActive());
            t.setSortNo(req.getSortNo() == null ? nextSortNo() : req.getSortNo());
        } else {
            t = tplMapper.selectById(req.getId());
            if (t == null) {
                throw BizException.notFound("模板不存在");
            }
            if (req.getActive() != null) {
                t.setActive(req.getActive());
            }
            if (req.getSortNo() != null) {
                t.setSortNo(req.getSortNo());
            }
        }
        t.setSysCode(code);
        t.setSysName(req.getSysName().trim());
        t.setShortName(nvl(req.getShortName()));
        t.setMntSystem(req.getMntSystem() == null || req.getMntSystem().isBlank() ? "OTHER" : req.getMntSystem());
        t.setDocNo(nvl(req.getDocNo()));
        t.setDocVersion(nvl(req.getDocVersion()));
        t.setEffDate(nvl(req.getEffDate()));
        try {
            if (t.getId() == null) {
                tplMapper.insert(t);
            } else {
                tplMapper.updateById(t);
            }
            syncCats(t.getId(), req.getCats());
        } catch (DuplicateKeyException e) {
            // 并发新建同 sys_code（或同模板内重复 cat_code）撞唯一键 → 统一报冲突，不露 500
            throw BizException.conflict("模板编码已存在");
        }
        return t.getId();
    }

    /** 按 catCode 差量同步：有的更新、新的插入、请求里没有的逻辑删除 */
    private void syncCats(Long tplId, List<TplSaveRequest.Cat> reqCats) {
        List<TplSaveRequest.Cat> incoming = reqCats == null ? List.of() : reqCats;
        List<MntReportTplCat> existing = catMapper.selectList(new LambdaQueryWrapper<MntReportTplCat>()
                .eq(MntReportTplCat::getTplId, tplId));
        Map<String, MntReportTplCat> byCode = existing.stream()
                .collect(Collectors.toMap(MntReportTplCat::getCatCode, c -> c, (a, b) -> a, LinkedHashMap::new));

        int i = 0;
        for (TplSaveRequest.Cat rc : incoming) {
            String code = rc.getCatCode().trim();
            MntReportTplCat c = byCode.remove(code);
            boolean isNew = c == null;
            if (isNew) {
                c = new MntReportTplCat();
                c.setTplId(tplId);
                c.setCatCode(code);
            }
            c.setCatName(rc.getCatName().trim());
            c.setItems(nvl(rc.getItems()));
            c.setMaterials(nvl(rc.getMaterials()));
            // 结构化视图跟着文本一起更新，否则模板改了检查项、items_json 还是旧的
            c.setItemsJson(ReportItemConverter.toJson(
                    ReportItemConverter.fromText(rc.getItems(), null)));
            c.setSortNo(rc.getSortNo() == null ? i : rc.getSortNo());
            if (isNew) {
                catMapper.insert(c);
            } else {
                catMapper.updateById(c);
            }
            i++;
        }
        // 请求里已移除的类别：物理删，否则 (tpl_id, cat_code) 唯一键仍被逻辑删的旧行占着
        for (MntReportTplCat orphan : byCode.values()) {
            catMapper.physicalDeleteById(orphan.getId());
        }
    }

    @Transactional
    public void delete(Long id) {
        MntReportTpl t = tplMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("模板不存在");
        }
        // 物理删：逻辑删会留下占着 uk_report_tpl_code / uk_report_tpl_cat 的行，同码重建会唯一键冲突
        catMapper.physicalDeleteByTplId(id);
        tplMapper.physicalDeleteById(id);
    }

    /** 排序号取「现存最大 sort_no + 1」，删中间模板后新建不会和遗留 sort_no 重复 */
    private int nextSortNo() {
        List<MntReportTpl> last = tplMapper.selectList(new LambdaQueryWrapper<MntReportTpl>()
                .select(MntReportTpl::getSortNo)
                .orderByDesc(MntReportTpl::getSortNo)
                .last("limit 1"));
        if (last.isEmpty() || last.get(0).getSortNo() == null) {
            return 0;
        }
        return last.get(0).getSortNo() + 1;
    }

    // ---------------------------------------------------------------- 内置模板灌入

    /**
     * 幂等灌入内置模板：仅当表为空时执行，避免覆盖用户在线改过的内容。
     * 返回实际写入的模板数。
     */
    @Transactional
    public int seedIfEmpty(List<SeedTpl> seeds) {
        Long n = tplMapper.selectCount(null);
        if (n != null && n > 0) {
            return 0;
        }
        int i = 0;
        for (SeedTpl s : seeds) {
            MntReportTpl t = new MntReportTpl();
            t.setSysCode(s.sysCode());
            t.setSysName(s.sysName());
            t.setShortName(s.shortName());
            t.setMntSystem(s.mntSystem());
            t.setDocNo(s.docNo());
            t.setDocVersion(s.docVersion());
            t.setEffDate(s.effDate());
            t.setSortNo(i);
            t.setActive(1);
            tplMapper.insert(t);
            int j = 0;
            for (SeedCat c : s.cats()) {
                MntReportTplCat cat = new MntReportTplCat();
                cat.setTplId(t.getId());
                cat.setCatCode(c.catCode());
                cat.setCatName(c.catName());
                String itemsText = String.join("\n", c.items());
                cat.setItems(itemsText);
                cat.setItemsJson(ReportItemConverter.toJson(
                        ReportItemConverter.fromText(itemsText, null)));
                cat.setMaterials(c.materials());
                cat.setSortNo(j++);
                catMapper.insert(cat);
            }
            i++;
        }
        return i;
    }

    /** 恢复内置模板：清空后重新灌入 */
    @Transactional
    public int reset(List<SeedTpl> seeds) {
        // 物理清空再灌入，连续 reset 不会撞唯一键
        catMapper.physicalDeleteAll();
        tplMapper.physicalDeleteAll();
        return seedIfEmpty(seeds);
    }

    public record SeedTpl(String sysCode, String sysName, String shortName, String mntSystem,
                          String docNo, String docVersion, String effDate, List<SeedCat> cats) {
    }

    public record SeedCat(String catCode, String catName, List<String> items, String materials) {
    }

    // ---------------------------------------------------------------- 内部工具

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static List<String> splitLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split("\\R"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static ReportTplVo toVo(MntReportTpl t) {
        ReportTplVo vo = new ReportTplVo();
        vo.setId(t.getId());
        vo.setSysCode(t.getSysCode());
        vo.setSysName(t.getSysName());
        vo.setShortName(t.getShortName());
        vo.setMntSystem(t.getMntSystem());
        vo.setDocNo(t.getDocNo());
        vo.setDocVersion(t.getDocVersion());
        vo.setEffDate(t.getEffDate());
        vo.setSortNo(t.getSortNo());
        vo.setActive(t.getActive());
        return vo;
    }

    private static ReportTplVo.Cat toCatVo(MntReportTplCat c) {
        ReportTplVo.Cat vo = new ReportTplVo.Cat();
        vo.setId(c.getId());
        vo.setCatCode(c.getCatCode());
        vo.setCatName(c.getCatName());
        vo.setItems(c.getItems());
        vo.setMaterials(c.getMaterials());
        vo.setSortNo(c.getSortNo());
        return vo;
    }
}
