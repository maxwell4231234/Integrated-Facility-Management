package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsQrResolvedVo;
import com.company.pm.inspection.dto.vo.InsScanVo;
import com.company.pm.inspection.dto.vo.InsTaskVo;
import com.company.pm.inspection.dto.vo.InsTplBundleVo;
import com.company.pm.inspection.dto.vo.InsTplItemVo;
import com.company.pm.inspection.entity.InsRecord;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.entity.InsTpl;
import com.company.pm.inspection.entity.InsTplVer;
import com.company.pm.inspection.mapper.InsRecordMapper;
import com.company.pm.inspection.mapper.InsTaskMapper;
import com.company.pm.inspection.mapper.InsTplMapper;
import com.company.pm.inspection.mapper.InsTplVerMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 移动端扫码：把「扫到的码」翻译成「现在该做什么」。
 *
 * <p>签名与设备状态复用 {@link InsQrService#resolve}（先验签、再判状态，13010 / 13003 都在那里），
 * 这里只解决「扫到设备之后」的问题。
 *
 * <p><b>任务挑选顺序</b>（同一台设备同一天可能有多条任务：多班次、多计划、手工补单）：
 * <ol>
 *   <li>我正在执行（{@code IN_PROGRESS}）—— 半截的活儿优先接着做</li>
 *   <li>分给我的待执行（{@code PENDING}）—— 按窗口先后</li>
 *   <li>无人认领的待执行 —— 扫到就是你的，客户端调 {@code /start} 时会顺带认领</li>
 *   <li>别人的待执行 —— 仍然返回，但 {@code claimable=false} + 占用人姓名，
 *       界面提示走转派，而不是让人白填一遍再被 13005 拒</li>
 *   <li>今日已完成 —— 返回 {@code recordId}，跳结果页，不重复建单</li>
 *   <li>都不是 —— {@code NO_TASK}，返回设备 + 当前生效模板，按临时点检走</li>
 * </ol>
 *
 * <p><b>模板版本</b>：有任务时用任务自带的 {@code tpl_ver_id}（历史任务必须按当时的版本填，
 * 不能拿今天的最新版，否则阈值变了会把合格判成 NG）；无任务时才按「计划 → 历史任务」推断模板、
 * 再取当前生效版本。项目列表就是那一个版本的 {@code ins_tpl_item} 快照，不回头看项目库。
 */
@Service
public class InsMobileService {

    private final InsQrService qrService;
    private final InsTplService tplService;
    private final InsTaskMapper taskMapper;
    private final InsTplVerMapper verMapper;
    private final InsTplMapper tplMapper;
    private final InsRecordMapper recordMapper;
    private final JdbcTemplate jdbcTemplate;

    public InsMobileService(InsQrService qrService,
                            InsTplService tplService,
                            InsTaskMapper taskMapper,
                            InsTplVerMapper verMapper,
                            InsTplMapper tplMapper,
                            InsRecordMapper recordMapper,
                            JdbcTemplate jdbcTemplate) {
        this.qrService = qrService;
        this.tplService = tplService;
        this.taskMapper = taskMapper;
        this.verMapper = verMapper;
        this.tplMapper = tplMapper;
        this.recordMapper = recordMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- 扫码

    public InsScanVo scan(String code) {
        // 先验签、再判状态：设备停用/报废在这里就 13003，不往下走
        InsQrResolvedVo asset = qrService.resolve(code);

        InsScanVo vo = new InsScanVo();
        vo.setAssetId(asset.getAssetId());
        vo.setEqpNo(asset.getEqpNo());
        vo.setName(asset.getName());
        vo.setStatus(asset.getStatus());
        vo.setStatusLabel(asset.getStatusLabel());
        vo.setVia(asset.getVia());
        fillAssetMeta(vo);

        Long meId = currentUserId();
        LocalDate today = LocalDate.now();
        List<InsTask> tasks = taskMapper.selectList(new LambdaQueryWrapper<InsTask>()
                .eq(InsTask::getTargetType, InsConstants.TARGET_ASSET)
                .eq(InsTask::getTargetId, asset.getAssetId())
                .eq(InsTask::getBizDate, today)
                .orderByAsc(InsTask::getWindowStartAt)
                .orderByAsc(InsTask::getSlot)
                .orderByAsc(InsTask::getId));

        InsTask doing = null;
        InsTask pendingMine = null;
        InsTask pendingFree = null;
        InsTask pendingOther = null;
        InsTask done = null;
        int timedOut = 0;
        for (InsTask t : tasks) {
            String st = t.getStatus();
            if (InsConstants.TASK_DOING.equals(st)) {
                // 重复扫一台正在做的设备，不该因为「不是我的」就再开一条
                if (doing == null && isMine(t, meId)) {
                    doing = t;
                }
            } else if (InsConstants.TASK_PENDING.equals(st)) {
                if (isMine(t, meId)) {
                    if (pendingMine == null) {
                        pendingMine = t;
                    }
                } else if (t.getAssigneeId() == null) {
                    if (pendingFree == null) {
                        pendingFree = t;
                    }
                } else if (pendingOther == null) {
                    pendingOther = t;
                }
            } else if (InsConstants.TASK_DONE.equals(st)) {
                if (done == null || isLater(t, done)) {
                    done = t;
                }
            } else if (InsConstants.TASK_TIMEOUT.equals(st)) {
                timedOut++;
            }
        }

        if (doing != null) {
            return withTask(vo, doing, true, null, "继续未完成的点检");
        }
        if (pendingMine != null) {
            return withTask(vo, pendingMine, true, null, null);
        }
        if (pendingFree != null) {
            return withTask(vo, pendingFree, true, null, "该任务尚未认领，开始执行时会自动认领给你");
        }
        if (pendingOther != null) {
            return withTask(vo, pendingOther, false, pendingOther.getAssigneeName(),
                    "该任务已由 " + (pendingOther.getAssigneeName() == null ? "他人" : pendingOther.getAssigneeName())
                            + " 认领，需先转派给你");
        }
        if (done != null) {
            vo.setBranch(InsConstants.SCAN_DONE);
            vo.setTask(taskVo(done));
            vo.setRecordId(recordIdOf(done.getId()));
            vo.setTemplate(bundleOfTask(done));
            vo.setHint("该设备今日点检已完成" + (vo.getRecordId() == null ? "" : "，可直接查看记录"));
            return vo;
        }

        vo.setBranch(InsConstants.SCAN_NO_TASK);
        vo.setHint(timedOut > 0
                ? "今日任务已超时（" + timedOut + " 条），需由管理员补录"
                : "今日无计划任务，可按临时点检执行");
        fillCurrentTemplate(vo, asset, tasks);
        return vo;
    }

    // ---------------------------------------------------------------- 任务分支

    private InsScanVo withTask(InsScanVo vo, InsTask t, boolean claimable, String occupiedBy, String hint) {
        vo.setBranch(InsConstants.SCAN_TASK);
        vo.setTask(taskVo(t));
        vo.setClaimable(claimable);
        vo.setOccupiedByName(occupiedBy);
        vo.setTemplate(bundleOfTask(t));
        vo.setHint(hint);
        return vo;
    }

    private InsTaskVo taskVo(InsTask t) {
        InsTaskVo v = InsTaskVo.of(t);
        if (t.getPlanId() != null) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT name FROM ins_plan WHERE id = ?", t.getPlanId());
            if (!rows.isEmpty()) {
                v.setPlanName((String) rows.get(0).get("name"));
            }
        }
        return v;
    }

    /** 任务自带的版本；版本被物理删了才退到当前生效版本（正常不会发生） */
    private InsTplBundleVo bundleOfTask(InsTask t) {
        InsTplBundleVo b = bundleOfVer(t.getTplVerId(), InsConstants.TPL_SRC_TASK);
        if (b != null) {
            return b;
        }
        Long tplId = tplIdOfVer(t.getTplVerId());
        return tplId == null ? null : bundleOfCurrent(tplId);
    }

    private Long recordIdOf(Long taskId) {
        List<InsRecord> rows = recordMapper.selectList(new LambdaQueryWrapper<InsRecord>()
                .eq(InsRecord::getTaskId, taskId)
                .eq(InsRecord::getSuperseded, 0)
                .orderByDesc(InsRecord::getId)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0).getId();
    }

    // ---------------------------------------------------------------- 模板

    /** 无任务时的模板：先按计划，再按历史任务推断出模板，最后取「当前生效」版本 */
    private void fillCurrentTemplate(InsScanVo vo, InsQrResolvedVo asset, List<InsTask> tasks) {
        Long tplId = null;

        // 1) 今天这台设备上的任务（含已作废/超时）已经指明了模板
        for (InsTask t : tasks) {
            tplId = tplIdOfVer(t.getTplVerId());
            if (tplId != null) {
                break;
            }
        }

        // 2) 启用中的计划命中本设备：直接指定，或经分类祖先链覆盖
        if (tplId == null) {
            tplId = tplIdOfPlan(asset);
        }

        // 3) 历史上最近一次点检用的模板
        if (tplId == null) {
            tplId = tplIdOfLastTask(asset.getAssetId());
        }

        if (tplId == null) {
            vo.setHint("该设备未绑定点检计划，请先在后台建计划或指定模板后再做临时点检");
            return;
        }
        InsTplBundleVo b = bundleOfCurrent(tplId);
        if (b == null) {
            vo.setHint("该设备关联的模板暂无生效版本，请联系管理员发布后再点检");
            return;
        }
        vo.setTemplate(b);
    }

    private InsTplBundleVo bundleOfCurrent(Long tplId) {
        Long verId = tplService.publishedVersionAt(tplId, LocalDateTime.now());
        return verId == null ? null : bundleOfVer(verId, InsConstants.TPL_SRC_CURRENT);
    }

    private InsTplBundleVo bundleOfVer(Long verId, String source) {
        if (verId == null) {
            return null;
        }
        InsTplVer ver = verMapper.selectById(verId);
        if (ver == null) {
            return null;
        }
        InsTpl tpl = tplMapper.selectById(ver.getTplId());
        List<InsTplItemVo> items = tplService.items(verId);
        return InsTplBundleVo.of(ver.getTplId(), tpl == null ? null : tpl.getName(), ver, source, items);
    }

    private Long tplIdOfVer(Long verId) {
        if (verId == null) {
            return null;
        }
        InsTplVer ver = verMapper.selectById(verId);
        return ver == null ? null : ver.getTplId();
    }

    /**
     * 启用计划命中本设备。分类计划要匹配「本设备分类及其所有上级」——
     * 计划挂在「空调系统」上时要覆盖到「冷水机组」下面的设备，否则临时点检会找不到模板。
     */
    private Long tplIdOfPlan(InsQrResolvedVo asset) {
        Set<Long> chain = categoryChain(asset.getCategoryId());
        StringBuilder sql = new StringBuilder(
                "SELECT tpl_id FROM ins_plan WHERE deleted = 0 AND active = 1"
                        + " AND effective_from <= ?"
                        + " AND (effective_to IS NULL OR effective_to >= ?)"
                        + " AND ( (target_type = 'ASSET' AND target_id = ?)");
        List<Object> args = new ArrayList<>();
        LocalDate today = LocalDate.now();
        args.add(today);
        args.add(today);
        args.add(asset.getAssetId());
        if (!chain.isEmpty()) {
            sql.append(" OR (target_type = 'CATEGORY' AND target_id IN (")
                    .append(chain.stream().map(x -> "?").collect(Collectors.joining(",")))
                    .append("))");
            args.addAll(chain);
        }
        sql.append(" ) ORDER BY id DESC LIMIT 1");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        return rows.isEmpty() ? null : asLong(rows.get(0).get("tpl_id"));
    }

    private Long tplIdOfLastTask(Long assetId) {
        List<InsTask> rows = taskMapper.selectList(new LambdaQueryWrapper<InsTask>()
                .eq(InsTask::getTargetType, InsConstants.TARGET_ASSET)
                .eq(InsTask::getTargetId, assetId)
                .isNotNull(InsTask::getTplVerId)
                .orderByDesc(InsTask::getId)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : tplIdOfVer(rows.get(0).getTplVerId());
    }

    /** 设备分类的祖先链（含自身），最多 32 层，够任何现实的组织深度 */
    private Set<Long> categoryChain(Long categoryId) {
        Set<Long> out = new LinkedHashSet<>();
        Long cur = categoryId;
        int guard = 0;
        while (cur != null && cur > 0 && guard++ < 32 && out.add(cur)) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT parent_id FROM eqp_category WHERE id = ?", cur);
            if (rows.isEmpty()) {
                break;
            }
            Object p = rows.get(0).get("parent_id");
            cur = p == null ? null : ((Number) p).longValue();
        }
        return out;
    }

    // ---------------------------------------------------------------- 设备补充字段

    private void fillAssetMeta(InsScanVo vo) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT c.name AS category_name, l.name AS location_name"
                        + " FROM eqp_asset a"
                        + " LEFT JOIN eqp_category c ON c.id = a.category_id"
                        + " LEFT JOIN eqp_location l ON l.id = a.location_id"
                        + " WHERE a.id = ?", vo.getAssetId());
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> r = rows.get(0);
        vo.setCategoryName((String) r.get("category_name"));
        vo.setLocationName((String) r.get("location_name"));
    }

    // ---------------------------------------------------------------- 内部

    private static boolean isMine(InsTask t, Long meId) {
        return meId != null && meId.equals(t.getAssigneeId());
    }

    /** 同一业务日多条 DONE（多班次）时取最后完成的 */
    private static boolean isLater(InsTask a, InsTask b) {
        LocalDateTime x = a.getFinishedAt();
        LocalDateTime y = b.getFinishedAt();
        if (x == null) {
            return false;
        }
        return y == null || x.isAfter(y);
    }

    private static Long currentUserId() {
        LoginUser me = UserContext.get();
        return me == null ? null : me.getId();
    }

    private static Long asLong(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }
}
