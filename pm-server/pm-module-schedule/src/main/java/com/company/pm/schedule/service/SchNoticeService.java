package com.company.pm.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.NoticeSendRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchNotice;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.mapper.SchNoticeMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.system.entity.SysUser;
import com.company.pm.system.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 站内信通知：排班发布、请假/调班审批结果、变更重排、资质到期提醒、排班确认。
 *
 * <p>receivers 两类：{@code PERSON}（排班人员档案，员工自助按关联账号查看）、{@code USER}（登录账号）。
 */
@Service
public class SchNoticeService {

    private final SchNoticeMapper mapper;
    private final SchPersonMapper personMapper;
    private final UserService userService;

    public SchNoticeService(SchNoticeMapper mapper, SchPersonMapper personMapper, UserService userService) {
        this.mapper = mapper;
        this.personMapper = personMapper;
        this.userService = userService;
    }

    @Transactional
    public Long send(String receiverType, Long receiverId, String kind, String title, String content,
                     String refType, Long refId) {
        if (!"PERSON".equals(receiverType) && !"USER".equals(receiverType)) {
            throw BizException.param("通知接收人类型不合法");
        }
        if (receiverId == null) {
            throw BizException.param("通知接收人不能为空");
        }
        if (!StringUtils.hasText(title)) {
            throw BizException.param("通知标题不能为空");
        }
        String k = StringUtils.hasText(kind) ? kind.trim().toUpperCase() : "SYSTEM";
        if (!SchConstants.NOTICE_KINDS.containsKey(k)) {
            k = "SYSTEM";
        }
        SchNotice n = new SchNotice();
        n.setReceiverType(receiverType);
        n.setReceiverId(receiverId);
        n.setKind(k);
        n.setTitle(title.trim());
        n.setContent(content);
        n.setRefType(refType);
        n.setRefId(refId);
        n.setReadFlag(0);
        mapper.insert(n);
        return n.getId();
    }

    @Transactional
    public Long sendToPerson(Long personId, String kind, String title, String content, String refType, Long refId) {
        if (personId == null) {
            return null;
        }
        return send("PERSON", personId, kind, title, content, refType, refId);
    }

    @Transactional
    public Long sendToUser(Long userId, String kind, String title, String content, String refType, Long refId) {
        if (userId == null) {
            return null;
        }
        return send("USER", userId, kind, title, content, refType, refId);
    }

    public List<SchVos.NoticeVo> list(String receiverType, Long receiverId, String kind, Integer readFlag) {
        List<SchNotice> rows = mapper.selectList(new LambdaQueryWrapper<SchNotice>()
                .eq(StringUtils.hasText(receiverType), SchNotice::getReceiverType, receiverType)
                .eq(receiverId != null, SchNotice::getReceiverId, receiverId)
                .eq(StringUtils.hasText(kind), SchNotice::getKind, kind)
                .eq(readFlag != null, SchNotice::getReadFlag, readFlag)
                .orderByDesc(SchNotice::getId));
        return toVos(rows);
    }

    public List<SchVos.NoticeVo> mine(Long userId) {
        if (userId == null) {
            return List.of();
        }
        Long personId = findPersonId(userId);
        List<SchNotice> rows = mapper.selectList(new LambdaQueryWrapper<SchNotice>()
                .and(w -> {
                    w.eq(SchNotice::getReceiverType, "USER").eq(SchNotice::getReceiverId, userId);
                    if (personId != null) {
                        w.or().eq(SchNotice::getReceiverType, "PERSON").eq(SchNotice::getReceiverId, personId);
                    }
                })
                .orderByDesc(SchNotice::getId));
        return toVos(rows);
    }

    public int unreadCount(Long userId) {
        if (userId == null) {
            return 0;
        }
        Long personId = findPersonId(userId);
        Long cnt = mapper.selectCount(new LambdaQueryWrapper<SchNotice>()
                .eq(SchNotice::getReadFlag, 0)
                .and(w -> {
                    w.eq(SchNotice::getReceiverType, "USER").eq(SchNotice::getReceiverId, userId);
                    if (personId != null) {
                        w.or().eq(SchNotice::getReceiverType, "PERSON").eq(SchNotice::getReceiverId, personId);
                    }
                }));
        return cnt == null ? 0 : cnt.intValue();
    }

    @Transactional
    public void markRead(Long id) {
        SchNotice n = requireNotice(id);
        if (n.getReadFlag() != null && n.getReadFlag() == 1) {
            return;
        }
        n.setReadFlag(1);
        n.setReadAt(LocalDateTime.now());
        RowGuard.updated(mapper.updateById(n), "通知已被他人修改，请刷新后重试");
    }

    @Transactional
    public void markMineRead(Long userId, Long id) {
        SchNotice n = requireNotice(id);
        if (!belongsToUser(n, userId)) {
            throw BizException.forbidden("无权操作该通知");
        }
        markRead(id);
    }

    @Transactional
    public int markAllRead(String receiverType, Long receiverId) {
        if (!StringUtils.hasText(receiverType) || receiverId == null) {
            throw BizException.param("接收人参数不完整");
        }
        return mapper.update(null, new LambdaUpdateWrapper<SchNotice>()
                .set(SchNotice::getReadFlag, 1)
                .set(SchNotice::getReadAt, LocalDateTime.now())
                .eq(SchNotice::getReceiverType, receiverType)
                .eq(SchNotice::getReceiverId, receiverId)
                .eq(SchNotice::getReadFlag, 0));
    }

    @Transactional
    public int markAllMineRead(Long userId) {
        if (userId == null) {
            return 0;
        }
        Long personId = findPersonId(userId);
        return mapper.update(null, new LambdaUpdateWrapper<SchNotice>()
                .set(SchNotice::getReadFlag, 1)
                .set(SchNotice::getReadAt, LocalDateTime.now())
                .eq(SchNotice::getReadFlag, 0)
                .and(w -> {
                    w.eq(SchNotice::getReceiverType, "USER").eq(SchNotice::getReceiverId, userId);
                    if (personId != null) {
                        w.or().eq(SchNotice::getReceiverType, "PERSON").eq(SchNotice::getReceiverId, personId);
                    }
                }));
    }

    @Transactional
    public int sendBatch(NoticeSendRequest req) {
        if (req == null) {
            throw BizException.param("参数不能为空");
        }
        String receiverType = StringUtils.hasText(req.getReceiverType()) ? req.getReceiverType().trim().toUpperCase() : "PERSON";
        if (!"PERSON".equals(receiverType) && !"USER".equals(receiverType)) {
            throw BizException.param("接收人类型只能是 PERSON 或 USER");
        }
        if (req.getReceiverIds() == null || req.getReceiverIds().isEmpty()) {
            throw BizException.param("请选择接收人");
        }
        if (!StringUtils.hasText(req.getTitle())) {
            throw BizException.param("通知标题不能为空");
        }
        String kind = StringUtils.hasText(req.getKind()) ? req.getKind().trim().toUpperCase() : "SYSTEM";
        if (!SchConstants.NOTICE_KINDS.containsKey(kind)) {
            throw BizException.param("通知类型不合法：" + kind);
        }
        int count = 0;
        for (Long id : req.getReceiverIds()) {
            if (id == null) {
                continue;
            }
            if ("PERSON".equals(receiverType)) {
                if (personMapper.selectById(id) == null) {
                    throw BizException.param("接收人员不存在：" + id);
                }
            } else if (userService.getById(id) == null) {
                throw BizException.param("接收账号不存在：" + id);
            }
            send(receiverType, id, kind, req.getTitle(), req.getContent(), null, null);
            count++;
        }
        return count;
    }

    public SchNotice requireNotice(Long id) {
        SchNotice n = id == null ? null : mapper.selectById(id);
        if (n == null) {
            throw BizException.notFound("通知不存在或已删除");
        }
        return n;
    }

    private boolean belongsToUser(SchNotice n, Long userId) {
        if (userId == null) {
            return false;
        }
        if ("USER".equals(n.getReceiverType())) {
            return Objects.equals(n.getReceiverId(), userId);
        }
        if ("PERSON".equals(n.getReceiverType())) {
            Long personId = findPersonId(userId);
            return personId != null && Objects.equals(n.getReceiverId(), personId);
        }
        return false;
    }

    private Long findPersonId(Long userId) {
        SchPerson p = personMapper.selectOne(new LambdaQueryWrapper<SchPerson>()
                .eq(SchPerson::getUserId, userId).last("LIMIT 1"));
        return p == null ? null : p.getId();
    }

    private List<SchVos.NoticeVo> toVos(List<SchNotice> rows) {
        List<Long> personIds = new ArrayList<>();
        List<Long> userIds = new ArrayList<>();
        for (SchNotice n : rows) {
            if ("PERSON".equals(n.getReceiverType()) && n.getReceiverId() != null) {
                personIds.add(n.getReceiverId());
            } else if ("USER".equals(n.getReceiverType()) && n.getReceiverId() != null) {
                userIds.add(n.getReceiverId());
            }
        }
        Map<Long, String> personNames = new HashMap<>();
        if (!personIds.isEmpty()) {
            for (SchPerson p : personMapper.selectBatchIds(personIds)) {
                personNames.put(p.getId(), p.getName());
            }
        }
        Map<Long, String> userNames = userIds.isEmpty() ? Map.of() : userService.nameMap(userIds);
        List<SchVos.NoticeVo> out = new ArrayList<>();
        for (SchNotice n : rows) {
            SchVos.NoticeVo vo = new SchVos.NoticeVo();
            vo.setId(n.getId());
            vo.setReceiverType(n.getReceiverType());
            vo.setReceiverId(n.getReceiverId());
            if ("PERSON".equals(n.getReceiverType())) {
                vo.setReceiverName(personNames.get(n.getReceiverId()));
            } else {
                vo.setReceiverName(userNames.get(n.getReceiverId()));
            }
            vo.setKind(n.getKind());
            vo.setKindLabel(SchConstants.label(SchConstants.NOTICE_KINDS, n.getKind()));
            vo.setTitle(n.getTitle());
            vo.setContent(n.getContent());
            vo.setRefType(n.getRefType());
            vo.setRefId(n.getRefId());
            vo.setReadFlag(n.getReadFlag());
            vo.setReadAt(n.getReadAt());
            vo.setCreatedAt(n.getCreatedAt());
            out.add(vo);
        }
        return out;
    }
}
