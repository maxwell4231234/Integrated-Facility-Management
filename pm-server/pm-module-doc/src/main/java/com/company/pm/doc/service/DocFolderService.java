package com.company.pm.doc.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.request.DocFolderSaveRequest;
import com.company.pm.doc.dto.vo.DocFolderNodeVo;
import com.company.pm.doc.dto.vo.DocFolderTreeVo;
import com.company.pm.doc.entity.DocFile;
import com.company.pm.doc.entity.DocFolder;
import com.company.pm.doc.mapper.DocFileMapper;
import com.company.pm.doc.mapper.DocFolderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文件管理-文件夹树。
 * 口径：
 * - parent_id 根为 0，path 物化路径（1/4/9，同 eqp_location），depth 根=1，最大 5 级；
 * - 同父同名唯一（服务层校验；逻辑删除行会占 DB 唯一键，所以不建唯一键）；
 * - 移动只改本表 path/depth，不影响文件夹里的文件（doc_file.folder_id 不变）；
 * - 删除仅允许空文件夹（无子文件夹、无文件，文件含已作废）；
 * - 改名/移动不需要重建子树 path（path 里是 id 不是名称），只有换父级才批量改子树。
 */
@Service
public class DocFolderService {

    private static final long ROOT = DocConstants.ROOT_FOLDER;

    private final DocFolderMapper folderMapper;
    private final DocFileMapper fileMapper;

    public DocFolderService(DocFolderMapper folderMapper, DocFileMapper fileMapper) {
        this.folderMapper = folderMapper;
        this.fileMapper = fileMapper;
    }

    // ---------------------------------------------------------------- 查询

    /** 文件夹树 + 计数（直系未作废 / 含子树未作废）+ 根目录与全库计数 */
    public DocFolderTreeVo tree() {
        List<DocFolder> all = listAll();
        Map<Long, Long> direct = directFileCounts();
        Map<Long, DocFolderNodeVo> nodes = new LinkedHashMap<>();
        for (DocFolder f : all) {
            nodes.put(f.getId(), toNode(f, direct.getOrDefault(f.getId(), 0L)));
        }
        List<DocFolderNodeVo> roots = new ArrayList<>();
        for (DocFolder f : all) {
            DocFolderNodeVo node = nodes.get(f.getId());
            DocFolderNodeVo parent = f.getParentId() == null ? null : nodes.get(f.getParentId());
            if (parent == null) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        long folderTotal = 0;
        for (DocFolderNodeVo root : roots) {
            folderTotal += accumulate(root);
        }
        DocFolderTreeVo vo = new DocFolderTreeVo();
        long rootCount = direct.getOrDefault(ROOT, 0L);
        vo.setRootCount(rootCount);
        vo.setAllCount(rootCount + folderTotal);
        vo.setFolders(roots);
        return vo;
    }

    public List<DocFolder> listAll() {
        return folderMapper.selectList(new LambdaQueryWrapper<DocFolder>()
                .orderByAsc(DocFolder::getSortNo).orderByAsc(DocFolder::getId));
    }

    public DocFolder getEntity(Long id) {
        DocFolder f = id == null ? null : folderMapper.selectById(id);
        if (f == null) {
            throw BizException.notFound("文件夹不存在或已删除");
        }
        return f;
    }

    /** 校验并归一目标文件夹 id：null/<=0 返回根目录 0，其余必须存在 */
    public long requireFolder(Long folderId) {
        if (folderId == null || folderId <= 0) {
            return ROOT;
        }
        getEntity(folderId);
        return folderId;
    }

    /** 该文件夹及其所有下级 id（列表按文件夹筛选时用；不存在返回仅自身） */
    public Set<Long> subtreeIds(Long folderId) {
        DocFolder root = getEntity(folderId);
        String path = pathOf(root);
        Set<Long> ids = new HashSet<>();
        ids.add(folderId);
        for (DocFolder f : folderMapper.selectList(new LambdaQueryWrapper<DocFolder>()
                .and(w -> w.eq(DocFolder::getPath, path).or().likeRight(DocFolder::getPath, path + "/")))) {
            ids.add(f.getId());
        }
        return ids;
    }

    /** 全量文件夹 map（未删除），供列表拼 folderName / folderPath 与前端下拉 */
    public Map<Long, DocFolder> folderMap() {
        Map<Long, DocFolder> map = new LinkedHashMap<>();
        for (DocFolder f : listAll()) {
            map.put(f.getId(), f);
        }
        return map;
    }

    /** 全路径文案：A / B / C（不含根）；沿 parent_id 上溯并防环 */
    public String pathLabel(DocFolder folder, Map<Long, DocFolder> byId) {
        if (folder == null) {
            return "";
        }
        List<String> names = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        DocFolder cur = folder;
        while (cur != null && seen.add(cur.getId())) {
            names.add(0, cur.getName());
            Long pid = cur.getParentId();
            if (pid == null || pid <= 0) {
                break;
            }
            cur = byId == null ? null : byId.get(pid);
        }
        return String.join(" / ", names);
    }

    // ---------------------------------------------------------------- 写

    @Transactional
    public Long create(DocFolderSaveRequest req) {
        String name = normalizeName(req.getName());
        long parentId = req.getParentId() == null || req.getParentId() <= 0 ? ROOT : req.getParentId();
        DocFolder parent = null;
        int depth = 1;
        if (parentId > 0) {
            parent = getEntity(parentId);
            depth = depthOf(parent) + 1;
            if (depth > DocConstants.MAX_FOLDER_DEPTH) {
                throw BizException.param("文件夹层级最多 " + DocConstants.MAX_FOLDER_DEPTH + " 级");
            }
        }
        checkNameUnique(parentId, name, null);

        DocFolder f = new DocFolder();
        f.setParentId(parentId);
        f.setName(name);
        f.setDepth(depth);
        f.setSortNo(req.getSortNo() == null ? 0 : req.getSortNo());
        f.setRemark(trimToNull(req.getRemark()));
        folderMapper.insert(f);
        f.setPath(parent == null ? String.valueOf(f.getId()) : pathOf(parent) + "/" + f.getId());
        folderMapper.updateById(f);

        AuditContext.setTargetId(f.getId());
        AuditContext.setAfter(snapshot(f));
        return f.getId();
    }

    /** 重命名 / 改排序 / 备注（不改父级，移动走 move） */
    @Transactional
    public void update(Long id, DocFolderSaveRequest req) {
        DocFolder f = getEntity(id);
        String name = normalizeName(req.getName());
        long parentId = f.getParentId() == null ? ROOT : f.getParentId();
        checkNameUnique(parentId, name, id);

        AuditContext.setBefore(snapshot(f));
        AuditContext.setTargetId(id);
        f.setName(name);
        if (req.getSortNo() != null) {
            f.setSortNo(req.getSortNo());
        }
        f.setRemark(trimToNull(req.getRemark()));
        RowGuard.updated(folderMapper.updateById(f), "文件夹已被他人修改，请刷新后重试");
        AuditContext.setAfter(snapshot(f));
    }

    /** 移动到新父级（parentId 0 = 根）：校验成环、层级、同级重名，整棵子树 path/depth 同步 */
    @Transactional
    public void move(Long id, Long newParentId) {
        DocFolder f = getEntity(id);
        long targetId = newParentId == null || newParentId <= 0 ? ROOT : newParentId;
        if (targetId == id) {
            throw BizException.param("不能把文件夹移动到自身下");
        }
        String oldPath = pathOf(f);
        DocFolder target = null;
        int newDepth = 1;
        if (targetId > 0) {
            target = getEntity(targetId);
            String targetPath = pathOf(target);
            if (targetPath.equals(oldPath) || targetPath.startsWith(oldPath + "/")) {
                throw BizException.param("不能把文件夹移动到自己的子文件夹下");
            }
            newDepth = depthOf(target) + 1;
        }
        int oldDepth = depthOf(f);
        int subMaxDepth = maxDepthOfSubtree(oldPath);
        if (newDepth + (subMaxDepth - oldDepth) > DocConstants.MAX_FOLDER_DEPTH) {
            throw BizException.param("移动后文件夹层级超过 " + DocConstants.MAX_FOLDER_DEPTH + " 级");
        }
        long oldParentId = f.getParentId() == null ? ROOT : f.getParentId();
        if (oldParentId == targetId) {
            return; // 同级移动 = 不动
        }
        checkNameUnique(targetId, f.getName(), id);

        AuditContext.setBefore(snapshot(f));
        AuditContext.setTargetId(id);
        String newSelfPath = target == null ? String.valueOf(id) : pathOf(target) + "/" + id;
        int delta = newDepth - oldDepth;

        // 先改自身（父级 + 新 path/depth），再批量改子树：子树仍以旧 path 开头，前缀替换一次完成
        f.setParentId(targetId);
        f.setPath(newSelfPath);
        f.setDepth(newDepth);
        RowGuard.updated(folderMapper.updateById(f), "文件夹已被他人修改，请刷新后重试");
        folderMapper.moveSubtree(oldPath, newSelfPath, oldPath.length() + 1, delta);

        Map<String, Object> after = snapshotMap(f);
        after.put("fromParentId", oldParentId);
        AuditContext.setAfter(JsonUtils.toJsonQuietly(after, 2000));
    }

    /** 删除：仅空文件夹可删；非空返回 1009 并带数量 */
    @Transactional
    public void delete(Long id) {
        DocFolder f = getEntity(id);
        long children = folderMapper.selectCount(new LambdaQueryWrapper<DocFolder>()
                .eq(DocFolder::getParentId, id));
        if (children > 0) {
            throw BizException.conflict("文件夹下还有 " + children + " 个子文件夹，请先移走或删除");
        }
        long files = fileMapper.selectCount(new LambdaQueryWrapper<DocFile>()
                .eq(DocFile::getFolderId, id));
        if (files > 0) {
            throw BizException.conflict("文件夹下还有 " + files + " 份文件，请先移动到其他文件夹");
        }
        AuditContext.setBefore(snapshot(f));
        AuditContext.setTargetId(id);
        folderMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 内部

    private DocFolderNodeVo toNode(DocFolder f, long fileCount) {
        DocFolderNodeVo vo = new DocFolderNodeVo();
        vo.setId(f.getId());
        vo.setParentId(f.getParentId());
        vo.setName(f.getName());
        vo.setPath(f.getPath());
        vo.setDepth(f.getDepth());
        vo.setSortNo(f.getSortNo());
        vo.setRemark(f.getRemark());
        vo.setFileCount(fileCount);
        vo.setTotalCount(fileCount);
        return vo;
    }

    /** 自底向上累加 totalCount，返回本节点子树合计 */
    private long accumulate(DocFolderNodeVo node) {
        long sum = node.getFileCount() == null ? 0L : node.getFileCount();
        for (DocFolderNodeVo c : node.getChildren()) {
            sum += accumulate(c);
        }
        node.setTotalCount(sum);
        return sum;
    }

    /** 各文件夹直系未作废文件数（folder_id -> count；根目录 key=0） */
    private Map<Long, Long> directFileCounts() {
        Map<Long, Long> map = new HashMap<>();
        for (DocFile f : fileMapper.selectList(new LambdaQueryWrapper<DocFile>()
                .select(DocFile::getId, DocFile::getFolderId)
                .ne(DocFile::getStatus, DocConstants.ST_OBSOLETE))) {
            long fid = f.getFolderId() == null ? ROOT : f.getFolderId();
            map.merge(fid, 1L, Long::sum);
        }
        return map;
    }

    private int maxDepthOfSubtree(String path) {
        int max = 0;
        for (DocFolder f : folderMapper.selectList(new LambdaQueryWrapper<DocFolder>()
                .select(DocFolder::getId, DocFolder::getDepth)
                .and(w -> w.eq(DocFolder::getPath, path).or().likeRight(DocFolder::getPath, path + "/")))) {
            max = Math.max(max, depthOf(f));
        }
        return max;
    }

    private void checkNameUnique(long parentId, String name, Long excludeId) {
        LambdaQueryWrapper<DocFolder> w = new LambdaQueryWrapper<DocFolder>()
                .eq(DocFolder::getParentId, parentId)
                .eq(DocFolder::getName, name);
        if (excludeId != null) {
            w.ne(DocFolder::getId, excludeId);
        }
        if (folderMapper.selectCount(w) > 0) {
            throw BizException.conflict("同级下已存在同名文件夹「" + name + "」");
        }
    }

    private String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (!StringUtils.hasText(name)) {
            throw BizException.param("文件夹名称不能为空");
        }
        if (name.length() > DocConstants.MAX_FOLDER_NAME) {
            throw BizException.param("文件夹名称最多 " + DocConstants.MAX_FOLDER_NAME + " 字");
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            throw BizException.param("文件夹名称不能包含 / 或 \\ 字符");
        }
        return name;
    }

    private static String pathOf(DocFolder f) {
        return StringUtils.hasText(f.getPath()) ? f.getPath() : String.valueOf(f.getId());
    }

    private static int depthOf(DocFolder f) {
        return f.getDepth() == null || f.getDepth() < 1 ? 1 : f.getDepth();
    }

    private static String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    private Map<String, Object> snapshotMap(DocFolder f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.getId());
        m.put("parentId", f.getParentId());
        m.put("name", f.getName());
        m.put("path", f.getPath());
        m.put("depth", f.getDepth());
        m.put("sortNo", f.getSortNo());
        return m;
    }

    private String snapshot(DocFolder f) {
        return JsonUtils.toJsonQuietly(snapshotMap(f), 2000);
    }
}
