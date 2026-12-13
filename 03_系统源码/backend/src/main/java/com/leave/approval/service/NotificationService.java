package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.Notification;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.NotificationMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 站内通知：只做系统内消息，不接短信/邮件/微信。
 *
 * <p>使用 dedup_key 唯一键保证同一业务事件最多通知一次；重复插入被忽略。
 */
@Service
public class NotificationService {

    private final NotificationMapper notificationMapper;
    private final SysUserMapper userMapper;
    private final Clock clock;

    public NotificationService(NotificationMapper notificationMapper, SysUserMapper userMapper, Clock clock) {
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 写入一条站内通知；dedupKey 相同则静默忽略（幂等）。 */
    @Transactional
    public void notify(Long recipientId, String type, String title, String content,
                       String relatedType, Long relatedId, String dedupKey) {
        if (recipientId == null) {
            return;
        }
        Notification n = new Notification();
        n.setRecipientId(recipientId);
        n.setNoticeType(cut(type, 40));
        n.setNoticeTitle(cut(title, 200));
        n.setNoticeContent(cut(content, 500));
        n.setRelatedType(cut(relatedType, 40));
        n.setRelatedId(relatedId);
        n.setDedupKey(cut(dedupKey == null ? UUID.randomUUID().toString() : dedupKey, 160));
        try {
            notificationMapper.insert(n);
        } catch (DuplicateKeyException ignored) {
            // 同一事件重复触发：保留第一条即可
        }
    }

    public long unreadCount(LoginUser login) {
        SysUser me = requireUser(login);
        return notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getRecipientId, me.getId())
                .isNull(Notification::getReadAt));
    }

    public Map<String, Object> list(LoginUser login, Integer pageParam, Integer sizeParam, String readState, String type) {
        SysUser me = requireUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        long offset = (long) (page - 1) * size;

        LambdaQueryWrapper<Notification> filters = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getRecipientId, me.getId())
                .eq(type != null && !type.isBlank(), Notification::getNoticeType, type)
                .isNull("UNREAD".equals(readState), Notification::getReadAt)
                .isNotNull("READ".equals(readState), Notification::getReadAt);
        long total = notificationMapper.selectCount(filters);
        List<Notification> rows = notificationMapper.selectList(filters
                .orderByDesc(Notification::getCreatedAt)
                .orderByDesc(Notification::getId)
                .last("limit " + size + " offset " + offset));

        List<Map<String, Object>> items = new ArrayList<>();
        for (Notification n : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.getId());
            m.put("type", n.getNoticeType());
            m.put("title", n.getNoticeTitle());
            m.put("content", n.getNoticeContent());
            m.put("relatedType", n.getRelatedType());
            m.put("relatedId", n.getRelatedId());
            m.put("readAt", n.getReadAt());
            m.put("createdAt", n.getCreatedAt());
            items.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        data.put("unread", unreadCount(login));
        return data;
    }

    @Transactional
    public void markRead(LoginUser login, Long id) {
        SysUser me = requireUser(login);
        notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getId, id)
                .eq(Notification::getRecipientId, me.getId())
                .isNull(Notification::getReadAt)
                .set(Notification::getReadAt, now()));
    }

    @Transactional
    public void markAllRead(LoginUser login) {
        SysUser me = requireUser(login);
        notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getRecipientId, me.getId())
                .isNull(Notification::getReadAt)
                .set(Notification::getReadAt, now()));
    }

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return me;
    }

    private String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
