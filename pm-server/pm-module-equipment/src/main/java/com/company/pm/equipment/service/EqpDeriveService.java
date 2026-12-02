package com.company.pm.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.AssetSaveRequest;
import com.company.pm.equipment.dto.request.CategorySaveRequest;
import com.company.pm.equipment.dto.request.LocationSaveRequest;
import com.company.pm.equipment.dto.vo.DeriveResultVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpCategory;
import com.company.pm.equipment.entity.EqpLocation;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.company.pm.equipment.mapper.EqpCategoryMapper;
import com.company.pm.equipment.mapper.EqpLocationMapper;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.mapper.MntItemMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从现有维保项目名反推设备：一次把历史项目挂到设备上，解析不准的进「待核清单」。
 *
 * <p>解析规则（按优先级）：
 * <ol>
 *   <li>楼层/楼栋：从名称里取 {@code B1 / 3F / 3 层 / 3 号楼} 这类片段；</li>
 *   <li>设备名：去掉楼层片段、周期词（月度/季度/年度）、动作词（保养/维保/巡检/检查/清洗/更换）后剩下的部分；</li>
 *   <li>系统：沿用项目本身的 system；</li>
 *   <li>分类：先用设备名去匹配分类名称，匹配不到归到该系统的「其他设备」分类（自动创建）；</li>
 *   <li>位置：按楼层片段匹配位置树，匹配不到归到「未分配位置」（自动创建）。</li>
 * </ol>
 * 同一「设备名 + 系统」只建一条设备，多条维保项目共用一台设备。
 */
@Service
public class EqpDeriveService {

    /** 楼层 / 楼栋片段：B1、-1F、3F、3 层、3号楼、A 栋 */
    private static final Pattern FLOOR = Pattern.compile(
            "([A-Za-z]?\\d{1,2}\\s*[FfＦＬ层楼]|[Bb]\\d{1,2}|[A-Za-z]\\s*[栋幢座]|[负]\\s*\\d{1,2}\\s*层)");
    /** 周期与动作词，去掉后剩下设备名 */
    private static final String[] NOISE = {
            "月度", "季度", "半年度", "年度", "半月", "每周", "周度", "日常",
            "保养", "维保", "巡检", "检查", "检修", "维护", "清洗", "更换", "测试", "检测",
            "计划", "记录", "工作", "作业", "项目"
    };
    private static final String UNASSIGNED_LOCATION = "未分配位置";

    private final MntItemMapper itemMapper;
    private final EqpAssetMapper assetMapper;
    private final EqpCategoryMapper categoryMapper;
    private final EqpLocationMapper locationMapper;
    private final EqpAssetService assetService;
    private final EqpCategoryService categoryService;
    private final EqpLocationService locationService;

    public EqpDeriveService(MntItemMapper itemMapper, EqpAssetMapper assetMapper,
                            EqpCategoryMapper categoryMapper, EqpLocationMapper locationMapper,
                            EqpAssetService assetService, EqpCategoryService categoryService,
                            EqpLocationService locationService) {
        this.itemMapper = itemMapper;
        this.assetMapper = assetMapper;
        this.categoryMapper = categoryMapper;
        this.locationMapper = locationMapper;
        this.assetService = assetService;
        this.categoryService = categoryService;
        this.locationService = locationService;
    }

    @Transactional
    public DeriveResultVo derive(boolean dryRun, boolean onlyUnlinked) {
        List<MntItem> items = itemMapper.selectList(new LambdaQueryWrapper<MntItem>()
                .orderByAsc(MntItem::getSystem).orderByAsc(MntItem::getId));
        DeriveResultVo result = new DeriveResultVo();
        result.setDryRun(dryRun);

        // 同一批里「同名设备」只建一次：key = system|设备名
        Map<String, Long> created = new HashMap<>();
        int rowNo = 1;
        for (MntItem item : items) {
            if (onlyUnlinked && item.getEqpId() != null) {
                continue;
            }
            result.setTotal(result.getTotal() + 1);
            DeriveResultVo.Row row = new DeriveResultVo.Row(rowNo++, item.getId(), item.getName(), item.getSystem());
            String name = item.getName() == null ? "" : item.getName().trim();
            if (name.isEmpty()) {
                row.setStatus("FAIL");
                row.setStatusLabel("解析失败");
                row.setMessage("项目名为空");
                result.setFailed(result.getFailed() + 1);
                result.getRows().add(row);
                continue;
            }
            String floor = findFloor(name);
            String deviceName = cleanName(name, floor);
            String key = (item.getSystem() == null ? "OTHER" : item.getSystem()) + "|" + deviceName;
            row.setParsedName(deviceName);
            row.setParsedSystem(EqpConstants.sysLabel(item.getSystem()));
            row.setParsedFloor(floor == null ? "" : floor);

            Long assetId = created.get(key);
            if (assetId != null) {
                row.setAssetId(assetId);
                row.setStatus(dryRun ? "MATCH" : "LINKED");
                row.setStatusLabel(dryRun ? "将复用同一台设备" : "已挂到同一台设备");
                if (!dryRun) {
                    link(item, assetId);
                    result.setLinked(result.getLinked() + 1);
                }
                result.getRows().add(row);
                continue;
            }

            // 已有同名设备（人工建过）直接复用
            EqpAsset exist = assetMapper.selectOne(new LambdaQueryWrapper<EqpAsset>()
                    .eq(EqpAsset::getActive, 1)
                    .eq(EqpAsset::getName, deviceName)
                    .eq(EqpAsset::getSystem, item.getSystem() == null ? "OTHER" : item.getSystem())
                    .last("LIMIT 1"));
            if (exist != null) {
                row.setAssetId(exist.getId());
                row.setEqpNo(exist.getEqpNo());
                row.setStatus(dryRun ? "MATCH" : "LINKED");
                row.setStatusLabel(dryRun ? "将挂到已有设备" : "已挂到已有设备");
                created.put(key, exist.getId());
                if (!dryRun) {
                    link(item, exist.getId());
                    result.setLinked(result.getLinked() + 1);
                }
                result.getRows().add(row);
                continue;
            }

            if (dryRun) {
                row.setStatus("MATCH");
                row.setStatusLabel("将新建设备");
                row.setMessage(buildPreview(deviceName, item.getSystem(), floor));
                // 预演也要占位，避免同名出现两次「将新建」
                created.put(key, -1L);
                result.getRows().add(row);
                continue;
            }

            try {
                Long catId = ensureCategory(item.getSystem());
                Long locId = ensureLocation(floor);
                AssetSaveRequest req = new AssetSaveRequest();
                req.setName(deviceName);
                req.setCategoryId(catId);
                req.setSystem(item.getSystem() == null ? "OTHER" : item.getSystem());
                req.setLocationId(locId);
                req.setCritical("B");
                req.setStatus(EqpConstants.STATUS_IN_USE);
                req.setKeeper(item.getOwner());
                req.setVendor(item.getVendor());
                req.setSpec(item.getContent());
                req.setRemark("由维保项目「" + name + "」反推");
                req.setReason("由维保项目反推建档");
                Long id = assetService.create(req);
                link(item, id);
                created.put(key, id);
                EqpAsset a = assetMapper.selectById(id);
                row.setAssetId(id);
                row.setEqpNo(a == null ? "" : a.getEqpNo());
                row.setStatus("CREATED");
                row.setStatusLabel("已新建设备");
                row.setMessage(buildPreview(deviceName, item.getSystem(), floor));
                result.setCreated(result.getCreated() + 1);
            } catch (Exception e) {
                row.setStatus("FAIL");
                row.setStatusLabel("建档失败");
                row.setMessage(e.getMessage());
                result.setFailed(result.getFailed() + 1);
            }
            result.getRows().add(row);
        }
        return result;
    }

    private void link(MntItem item, Long assetId) {
        item.setEqpId(assetId);
        itemMapper.updateById(item);
    }

    private String buildPreview(String deviceName, String system, String floor) {
        return "设备名「" + deviceName + "」· 系统 " + EqpConstants.sysLabel(system)
                + (StringUtils.hasText(floor) ? " · 位置线索 " + floor : "");
    }

    // ---------------------------------------------------------------- 解析

    private String findFloor(String name) {
        Matcher m = FLOOR.matcher(name);
        while (m.find()) {
            String s = m.group(1).trim();
            // 「1# 机组」这类不是楼层，只有带 F/层/楼/栋/B 的才算
            if (s.matches(".*[FfＦＬ层楼栋幢座].*") || s.matches("[Bb]\\d{1,2}")) {
                return s;
            }
        }
        return null;
    }

    private String cleanName(String name, String floor) {
        String s = name;
        if (floor != null) {
            s = s.replace(floor, " ");
        }
        for (String n : NOISE) {
            s = s.replace(n, " ");
        }
        s = s.replaceAll("[（(].*?[)）]", " ");
        s = s.replaceAll("^[\\s\\-—·、,，.。:：]+", "");
        s = s.replaceAll("[\\s\\-—·、,，.。:：]+$", "");
        s = s.replaceAll("\\s{2,}", " ").trim();
        return s.isEmpty() ? name : s;
    }

    // ---------------------------------------------------------------- 兜底主数据

    /** 该系统的「其他设备」分类，没有就建一个（保证反推在空库上也能跑） */
    private Long ensureCategory(String system) {
        String sys = StringUtils.hasText(system) ? system : "OTHER";
        String code = "AUTO-" + sys;
        EqpCategory exist = categoryMapper.selectOne(new LambdaQueryWrapper<EqpCategory>()
                .eq(EqpCategory::getCode, code).last("LIMIT 1"));
        if (exist != null) {
            return exist.getId();
        }
        CategorySaveRequest req = new CategorySaveRequest();
        req.setCode(code);
        req.setName(EqpConstants.sysLabel(sys) + "其他设备");
        req.setSystem(sys);
        req.setDefaultCycle("QUARTER");
        req.setDefaultMode("SELF");
        req.setAbbr(EqpConstants.abbr(sys));
        req.setRemark("反推设备时自动创建，可改名后继续使用");
        return categoryService.create(req);
    }

    /** 楼层片段对应的房间；匹配不到就用「未分配位置」 */
    private Long ensureLocation(String floor) {
        if (StringUtils.hasText(floor)) {
            Long id = locationService.resolveByPathOrName(floor);
            if (id != null) {
                return id;
            }
            // 位置树里没有这个楼层，就在「未分配位置」下面挂一个
        }
        EqpLocation root = locationMapper.selectOne(new LambdaQueryWrapper<EqpLocation>()
                .eq(EqpLocation::getCode, "UNASSIGNED").last("LIMIT 1"));
        if (root != null) {
            return root.getId();
        }
        LocationSaveRequest req = new LocationSaveRequest();
        req.setCode("UNASSIGNED");
        req.setName(UNASSIGNED_LOCATION);
        req.setParentId(0L);
        req.setLevel("PARK");
        req.setRemark("反推设备时自动创建，核对后请把设备调拨到真实位置");
        return locationService.create(req);
    }

    /** 解析预览：只解析不落库，前端「先看看」用 */
    public List<DeriveResultVo.Row> preview() {
        DeriveResultVo r = derive(true, true);
        return new ArrayList<>(r.getRows());
    }
}
