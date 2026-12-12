package com.leave.approval.job;

import com.leave.approval.entity.ReturnReminder;
import com.leave.approval.mapper.ReturnReminderMapper;
import com.leave.approval.mapper.UserClassScopeMapper;
import com.leave.approval.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 返校销假三日提醒任务。
 *
 * <p>扫描“假期结束已满 3 天仍未确认返校”或“学生已确认、辅导员超过 3 天未核验”的申请，
 * 给该班级当前生效的辅导员写一条 return_reminder（唯一键防重）和一条站内通知。
 * 仅站内投递，不接短信/邮件。
 */
@Component
public class CheckInReminderJob {

    private static final Logger log = LoggerFactory.getLogger(CheckInReminderJob.class);

    private final ReturnReminderMapper reminderMapper;
    private final UserClassScopeMapper classScopeMapper;
    private final NotificationService notificationService;
    private final Clock clock;

    public CheckInReminderJob(ReturnReminderMapper reminderMapper,
                              UserClassScopeMapper classScopeMapper,
                              NotificationService notificationService,
                              Clock clock) {
        this.reminderMapper = reminderMapper;
        this.classScopeMapper = classScopeMapper;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 600_000)
    @Transactional
    public void scan() {
        LocalDateTime now = LocalDateTime.now(clock);
        // 三日按自然日：结束日期 + 3 天的当天 00:00 起算，而不是精确 72 小时
        LocalDateTime threshold = now.toLocalDate().minusDays(3).atStartOfDay();
        try {
            List<Map<String, Object>> due = reminderMapper.selectDue(threshold, threshold);
            for (Map<String, Object> row : due) {
                Long requestId = number(row.get("requestId"));
                Long classId = number(row.get("classId"));
                if (requestId == null || classId == null) {
                    continue;
                }
                String requestNo = String.valueOf(row.getOrDefault("requestNo", ""));
                String studentName = String.valueOf(row.getOrDefault("studentName", ""));
                LocalDateTime endTime = ldt(row.get("endTime"));
                LocalDateTime confirmedAt = ldt(row.get("confirmedAt"));
                if (endTime == null) {
                    continue;
                }
                LocalDateTime dueAt = (confirmedAt == null ? endTime : confirmedAt).plusDays(3);
                List<Long> counselors = classScopeMapper.selectCounselorIdsByClass(classId);
                for (Long counselorId : counselors) {
                    // sequence_no 之前恒为 1，唯一键导致一次提醒后永不再次提醒。
                    // 现在按“申请+接收人+类型”递增，并限制每天最多一次、最多 3 次，避免刷屏。
                    String type = "RETURN_CHECKIN_OVERDUE";
                    int seq = reminderMapper.selectMaxSequenceNo(requestId, counselorId, type) + 1;
                    if (seq > 3) {
                        continue;
                    }
                    LocalDateTime lastSent = reminderMapper.selectLastSentAt(requestId, counselorId, type);
                    if (lastSent != null && now.isBefore(lastSent.plusDays(1))) {
                        continue;
                    }
                    ReturnReminder reminder = new ReturnReminder();
                    reminder.setRequestId(requestId);
                    reminder.setRecipientId(counselorId);
                    reminder.setReminderType(type);
                    reminder.setSequenceNo(seq);
                    reminder.setDueAt(dueAt);
                    reminder.setDeliveryStatus("SENT");
                    reminder.setAttemptCount(1);
                    reminder.setLastAttemptAt(now);
                    reminder.setSentAt(now);
                    try {
                        reminderMapper.insert(reminder);
                    } catch (DuplicateKeyException ignored) {
                        continue;
                    }
                    notificationService.notify(counselorId, "CHECKIN_OVERDUE",
                            "有学生返校超 3 日未完成销假",
                            "单号 " + requestNo + "，学生 " + studentName + "，请核实返校情况并登记结果",
                            "LEAVE_REQUEST", requestId,
                            "CHECKIN_OVERDUE:" + requestId + ":" + counselorId);
                }
            }
        } catch (Exception e) {
            log.warn("返校销假提醒任务失败：{}", e.getMessage());
        }
    }

    private Long number(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    private LocalDateTime ldt(Object value) {
        if (value instanceof LocalDateTime l) {
            return l;
        }
        if (value instanceof java.sql.Timestamp t) {
            return t.toLocalDateTime();
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate().atStartOfDay();
        }
        return null;
    }
}
