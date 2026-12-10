package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * “已办”统一分页：审批节点 + 销假核验合并为一个派生表后排序、LIMIT/OFFSET，
 * 避免两类记录各自分页再合并造成的漏单/重复。
 */
public interface HandledMapper {

    @Select("<script>" +
            "SELECT * FROM (" +
            "  SELECT 'APPROVAL' AS kind, r.id AS id, r.request_no AS requestNo, r.status AS status, " +
            "         s.action AS action, s.comment AS comment, s.acted_at AS actedAt, " +
            "         s.step_no AS stepNo, s.round_no AS roundNo, " +
            "         v.student_name_snapshot AS studentName, v.student_no_snapshot AS studentNo, " +
            "         v.class_name_snapshot AS className, v.leave_type_name_snapshot AS typeName, " +
            "         v.start_time AS startTime, v.end_time AS endTime, v.duration_days AS days " +
            "  FROM approval_step s " +
            "  JOIN leave_request r ON r.id = s.request_id " +
            "  LEFT JOIN leave_request_revision v ON v.request_id = r.id " +
            "       AND v.revision_no = r.current_revision_no " +
            "  WHERE s.assigned_user_id = #{userId} AND s.action IS NOT NULL " +
            "  UNION ALL " +
            "  SELECT 'CHECKIN', r.id, r.request_no, r.status, " +
            "         rr.verification_result, rr.counselor_note, rr.counselor_verified_at, " +
            "         NULL, NULL, v.student_name_snapshot, v.student_no_snapshot, " +
            "         v.class_name_snapshot, v.leave_type_name_snapshot, " +
            "         v.start_time, v.end_time, v.duration_days " +
            "  FROM return_record rr " +
            "  JOIN leave_request r ON r.id = rr.request_id " +
            "  LEFT JOIN leave_request_revision v ON v.request_id = r.id " +
            "       AND v.revision_no = r.current_revision_no " +
            "  WHERE rr.counselor_id = #{userId} AND rr.counselor_verified_at IS NOT NULL " +
            ") t ORDER BY t.actedAt DESC, t.id DESC LIMIT #{size} OFFSET #{offset}" +
            "</script>")
    List<Map<String, Object>> selectPage(@Param("userId") Long userId,
                                         @Param("offset") long offset,
                                         @Param("size") int size);

    @Select("SELECT COUNT(*) FROM (" +
            "  SELECT 1 FROM approval_step s WHERE s.assigned_user_id = #{userId} AND s.action IS NOT NULL " +
            "  UNION ALL " +
            "  SELECT 1 FROM return_record rr WHERE rr.counselor_id = #{userId} AND rr.counselor_verified_at IS NOT NULL" +
            ") t")
    long count(@Param("userId") Long userId);
}
