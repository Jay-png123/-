package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.ReturnReminder;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface ReturnReminderMapper extends BaseMapper<ReturnReminder> {

    /**
     * 找出已到“三日”提醒时点、且尚未完成销假的申请。
     *
     * <p>两条分支：学生尚未确认返校的，以假期结束时间起算；学生已确认但辅导员尚未核验的，
     * 以学生确认时间起算。未完成销假包括没有销假记录，或记录状态为 WAITING_COUNSELOR/FOLLOW_UP。
     */
    @Select("SELECT req.id AS requestId, req.request_no AS requestNo, " +
            "v.end_time AS endTime, v.class_id_snapshot AS classId, " +
            "u.real_name AS studentName, u.student_no AS studentNo, " +
            "rr.student_confirmed_at AS confirmedAt " +
            "FROM leave_request req " +
            "JOIN leave_request_revision v ON v.request_id = req.id " +
            "  AND v.revision_no = req.current_revision_no " +
            "JOIN sys_user u ON u.id = req.student_id " +
            "LEFT JOIN return_record rr ON rr.request_id = req.id " +
            "WHERE req.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND ( " +
            "  (rr.id IS NULL AND v.end_time <= #{overdueBefore}) " +
            "  OR (rr.id IS NOT NULL AND rr.status IN ('WAITING_COUNSELOR', 'FOLLOW_UP') " +
            "      AND rr.student_confirmed_at IS NOT NULL " +
            "      AND rr.student_confirmed_at <= #{confirmedBefore}) " +
            ")")
    List<Map<String, Object>> selectDue(@Param("overdueBefore") LocalDateTime overdueBefore,
                                        @Param("confirmedBefore") LocalDateTime confirmedBefore);
}
