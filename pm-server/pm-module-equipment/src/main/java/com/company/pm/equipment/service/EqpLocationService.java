package com.company.pm.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.LocationSaveRequest;
import com.company.pm.equipment.dto.vo.LocationNodeVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpLocation;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.company.pm.equipment.mapper.EqpLocationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 位置树：园区 / 楼栋 / 楼层 / 机房 / 区域。
 * 物化路径（path = 1/4/9）用于按子树筛设备，改父子关系时整棵子树重算路径。
 */
@Service
public class EqpLocationService {

    private final EqpLocationMapper locationMapper;
    private final EqpAssetMapper assetMapper;

    public EqpLocationService(EqpLocationMapper locationMapper, EqpAssetMapper assetMapper) {
        this.locationMapper = locationMapper;
        this.assetMapper = assetMapper;
    }

    // ---------------------------------------------------------------- 查询

    /** 位置树 + 每个节点（含下级）的在账设备数 */
    public List<LocationNodeVo> tree(Integer activeOnly) {
        LambdaQueryWrapper<EqpLocation> w = new LambdaQueryWrapper<>();
        if (activeOnly != null && activeOnly == 1) {
            w.eq(EqpLocation::getActive, 1);
        }
        w.orderByAsc(EqpLocation::getSort).orderByAsc(EqpLocation::getId);
        List<EqpLocation> all = locationMapper.selectList(w);

        Map<Long, Long> direct = directCounts();
        Map<Long, LocationNodeVo> nodes = new HashMap<>();
        for (EqpLocation l : all) {
            nodes.put(l.getId(), toVo(l, direct.getOrDefault(l.getId(), 0L)));
        }
        List<LocationNodeVo> roots = new ArrayList<>();
        for (EqpLocation l : all) {
            LocationNodeVo vo = nodes.get(l.getId());
            LocationNodeVo parent = nodes.get(l.getParentId());
            if (parent == null) {
                roots.add(vo);
            } else {
                parent.getChildren().add(vo);
            }
        }
        // 父节点数量 = 自身 + 子孙，自底向上累加
        for (LocationNodeVo root : roots) {
            accumulate(root);
        }
        return roots;
    }

    private long accumulate(LocationNodeVo node) {
        long sum = node.getAssetCount() == null ? 0 : node.getAssetCount();
        for (LocationNodeVo c : node.getChildren()) {
            sum += accumulate(c);
        }
        node.setAssetCount(sum);
        return sum;
    }

    private Map<Long, Long> directCounts() {
        Map<Long, Long> map = new HashMap<>();
        for (EqpAsset a : assetMapper.selectList(new LambdaQueryWrapper<EqpAsset>()
                .select(EqpAsset::getId, EqpAsset::getLocationId)
                .eq(EqpAsset::getActive, 1))) {
            if (a.getLocationId() != null) {
                map.merge(a.getLocationId(), 1L, Long::sum);
            }
        }
        return map;
    }

    public LocationNodeVo toVo(EqpLocation l, long assetCount) {
        LocationNodeVo vo = new LocationNodeVo();
        vo.setId(l.getId());
        vo.setCode(l.getCode());
        vo.setName(l.getName());
        vo.setParentId(l.getParentId());
        vo.setLevel(l.getLevel());
        vo.setLevelLabel(EqpConstants.levelLabel(l.getLevel()));
        vo.setPath(l.getPath());
        vo.setManager(l.getManager());
        vo.setSort(l.getSort());
        vo.setActive(l.getActive());
        vo.setRemark(l.getRemark());
        vo.setAssetCount(assetCount);
        return vo;
    }

    public EqpLocation getEntity(Long id) {
        EqpLocation l = locationMapper.selectById(id);
        if (l == null) {
            throw BizException.notFound("位置不存在或已删除");
        }
        return l;
    }

    /** 位置全路径（含自身），用于列表展示与导入匹配：A 栋 / B1 / 水泵房 */
    public String fullPath(Long id) {
        if (id == null) {
            return "";
        }
        EqpLocation l = locationMapper.selectById(id);
        if (l == null) {
            return "";
        }
        List<String> names = new ArrayList<>();
        String path = l.getPath();
        if (StringUtils.hasText(path)) {
            for (String seg : path.split("/")) {
                if (!StringUtils.hasText(seg)) {
                    continue;
                }
                try {
                    EqpLocation p = locationMapper.selectById(Long.parseLong(seg.trim()));
                    if (p != null) {
                        names.add(p.getName());
                    }
                } catch (NumberFormatException ignored) {
                    // 路径里出现脏数据时跳过，不影响展示
                }
            }
        }
        if (names.isEmpty()) {
            names.add(l.getName());
        }
        return String.join(" / ", names);
    }

    /** 该位置及其所有下级 id（用于按位置子树筛设备） */
    public Set<Long> subtreeIds(Long id, boolean includeSelf) {
        Set<Long> ids = new HashSet<>();
        if (id == null) {
            return ids;
        }
        EqpLocation root = locationMapper.selectById(id);
        if (root == null) {
            return ids;
        }
        if (includeSelf) {
            ids.add(id);
        }
        String prefix = StringUtils.hasText(root.getPath()) ? root.getPath() : String.valueOf(id);
        for (EqpLocation l : locationMapper.selectList(null)) {
            String p = l.getPath();
            if (StringUtils.hasText(p) && p.startsWith(prefix + "/")) {
                ids.add(l.getId());
            }
        }
        return ids;
    }

    /** 按「A 栋 / B1 / 水泵房」或「水泵房」匹配位置 id，匹配不到返回 null */
    public Long resolveByPathOrName(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim().replace(" ", "");
        String[] segs = t.split("[/／>＞\\\\]");
        String leaf = segs[segs.length - 1];
        List<EqpLocation> all = locationMapper.selectList(null);
        // 优先按「末级名称 + 上级名称」精确匹配，避免同名机房串位置
        EqpLocation best = null;
        int bestHit = -1;
        for (EqpLocation l : all) {
            if (!leaf.equals(l.getName().replace(" ", ""))) {
                continue;
            }
            int hit = 0;
            if (segs.length > 1 && StringUtils.hasText(l.getPath())) {
                for (String seg : segs) {
                    if (matchPathSegment(l.getPath(), seg)) {
                        hit++;
                    }
                }
            }
            if (hit > bestHit) {
                bestHit = hit;
                best = l;
            }
        }
        return best == null ? null : best.getId();
    }

    private boolean matchPathSegment(String path, String name) {
        for (String seg : path.split("/")) {
            try {
                EqpLocation p = locationMapper.selectById(Long.parseLong(seg.trim()));
                if (p != null && p.getName().replace(" ", "").equals(name)) {
                    return true;
                }
            } catch (Exception ignored) {
                // 忽略脏路径
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(LocationSaveRequest req) {
        checkCodeUnique(req.getCode(), null);
        EqpLocation l = new EqpLocation();
        apply(l, req);
        locationMapper.insert(l);
        l.setPath(buildPath(l.getId(), l.getParentId()));
        locationMapper.updateById(l);
        return l.getId();
    }

    @Transactional
    public void update(Long id, LocationSaveRequest req) {
        EqpLocation l = getEntity(id);
        checkCodeUnique(req.getCode(), id);
        Long oldParent = l.getParentId();
        apply(l, req);
        if (!java.util.Objects.equals(oldParent, l.getParentId())) {
            if (isDescendant(id, l.getParentId())) {
                throw BizException.param("不能把位置挂到自己的下级节点下");
            }
            l.setPath(buildPath(id, l.getParentId()));
            locationMapper.updateById(l);
            // 子树的 path 要跟着重算
            refreshChildrenPath(l);
        } else {
            locationMapper.updateById(l);
        }
    }

    @Transactional
    public void delete(Long id) {
        long children = locationMapper.selectCount(new LambdaQueryWrapper<EqpLocation>()
                .eq(EqpLocation::getParentId, id));
        if (children > 0) {
            throw BizException.param("该位置下还有子位置，请先删除或移走子位置");
        }
        long assets = assetMapper.selectCount(new LambdaQueryWrapper<EqpAsset>()
                .eq(EqpAsset::getLocationId, id));
        if (assets > 0) {
            throw BizException.param("该位置下还有 " + assets + " 台设备，先把设备调拨到别的房间再删");
        }
        locationMapper.deleteById(id);
    }

    private void apply(EqpLocation l, LocationSaveRequest req) {
        l.setCode(req.getCode().trim());
        l.setName(req.getName().trim());
        l.setParentId(req.getParentId() == null || req.getParentId() <= 0 ? 0L : req.getParentId());
        l.setLevel(StringUtils.hasText(req.getLevel()) && EqpConstants.isLevel(req.getLevel())
                ? req.getLevel() : guessLevel(l.getParentId()));
        l.setManager(req.getManager());
        l.setSort(req.getSort() == null ? 100 : req.getSort());
        l.setActive(req.getActive() == null ? 1 : req.getActive());
        l.setRemark(req.getRemark());
    }

    /** 没填层级时按父节点推：父为空=园区，其余按父的下一级 */
    private String guessLevel(Long parentId) {
        if (parentId == null || parentId <= 0) {
            return "PARK";
        }
        EqpLocation parent = locationMapper.selectById(parentId);
        String pl = parent == null ? null : parent.getLevel();
        if ("PARK".equals(pl)) {
            return "BUILDING";
        }
        if ("BUILDING".equals(pl)) {
            return "FLOOR";
        }
        if ("FLOOR".equals(pl)) {
            return "ROOM";
        }
        return "AREA";
    }

    private String buildPath(Long id, Long parentId) {
        if (parentId == null || parentId <= 0) {
            return String.valueOf(id);
        }
        EqpLocation parent = locationMapper.selectById(parentId);
        if (parent == null) {
            return String.valueOf(id);
        }
        String pp = StringUtils.hasText(parent.getPath()) ? parent.getPath() : String.valueOf(parent.getId());
        return pp + "/" + id;
    }

    private void refreshChildrenPath(EqpLocation parent) {
        List<EqpLocation> children = locationMapper.selectList(new LambdaQueryWrapper<EqpLocation>()
                .eq(EqpLocation::getParentId, parent.getId()));
        children.sort(Comparator.comparing(EqpLocation::getId));
        for (EqpLocation c : children) {
            c.setPath(parent.getPath() + "/" + c.getId());
            locationMapper.updateById(c);
            refreshChildrenPath(c);
        }
    }

    private boolean isDescendant(Long id, Long maybeParent) {
        if (maybeParent == null || maybeParent <= 0) {
            return false;
        }
        EqpLocation p = locationMapper.selectById(maybeParent);
        if (p == null || p.getPath() == null) {
            return false;
        }
        return ("/" + p.getPath() + "/").contains("/" + id + "/");
    }

    private void checkCodeUnique(String code, Long excludeId) {
        LambdaQueryWrapper<EqpLocation> w = new LambdaQueryWrapper<EqpLocation>()
                .eq(EqpLocation::getCode, code.trim());
        if (excludeId != null) {
            w.ne(EqpLocation::getId, excludeId);
        }
        if (locationMapper.selectCount(w) > 0) {
            throw BizException.conflict("位置编码「" + code + "」已存在");
        }
    }

    /** 给前端下拉用：扁平的「全路径」列表 */
    public List<Map<String, Object>> options() {
        List<EqpLocation> all = locationMapper.selectList(new LambdaQueryWrapper<EqpLocation>()
                .eq(EqpLocation::getActive, 1)
                .orderByAsc(EqpLocation::getSort));
        Map<Long, EqpLocation> byId = new LinkedHashMap<>();
        for (EqpLocation l : all) {
            byId.put(l.getId(), l);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (EqpLocation l : all) {
            out.add(Map.of("id", l.getId(), "code", l.getCode(),
                    "label", fullPath(l.getId())));
        }
        return out;
    }
}
