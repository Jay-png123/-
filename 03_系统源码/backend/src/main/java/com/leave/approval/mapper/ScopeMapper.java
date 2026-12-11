package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 职责工作台：班级在册学生与在假/待审的批量统计查询（避免逐班 N+1）。 */
public interface ScopeMapper {

    /** 某班当前生效的在册学生用户 ID（仅 STUDENT 角色，排除辅导员等范围账号）。 */
    @Select("SELECT ur.user_id FROM user_class_scope cs " +
            "JOIN sys_user_role ur ON ur.id = cs.user_role_id " +
            "JOIN sys_role ro ON ro.id = ur.role_id " +
            "WHERE cs.class_id = #{classId} AND ro.role_code = 'STUDENT' AND ro.enabled = 1 " +
            "AND ur.effective_from <= NOW(3) " +
            "AND (ur.effective_to IS NULL OR ur.effective_to > NOW(3)) " +
            "AND cs.effective_from <= NOW(3) " +
            "AND (cs.effective_to IS NULL OR cs.effective_to > NOW(3))")
    List<Long> selectStudentUserIdsByClass(@Param("classId") Long classId);

    /** 当日处于请假中（已批准/休假中）的学生，按班级分组计数。 */
    @Select("<script>" +
            "SELECT v.class_id_snapshot AS classId, COUNT(DISTINCT r.student_id) AS onLeave " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND v.start_time &lt; #{dayEnd} AND v.end_time &gt; #{dayStart} " +
            "AND v.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> " +
            "GROUP BY v.class_id_snapshot" +
            "</script>")
    List<Map<String, Object>> countOnLeaveByClasses(@Param("classIds") List<Long> classIds,
                                                    @Param("dayStart") LocalDateTime dayStart,
                                                    @Param("dayEnd") LocalDateTime dayEnd);

    /** 待审批（PENDING）学生，按班级分组计数。 */
    @Select("<script>" +
            "SELECT v.class_id_snapshot AS classId, COUNT(DISTINCT r.student_id) AS pending " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.status = 'PENDING' " +
            "AND v.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> " +
            "GROUP BY v.class_id_snapshot" +
            "</script>")
    List<Map<String, Object>> countPendingByClasses(@Param("classIds") List<Long> classIds);

    /** 指定学生当日在假记录（名册状态用；只取履职字段，不含原因/去向/附件）。 */
    @Select("<script>" +
            "SELECT r.student_id AS studentId, r.id AS requestId, r.request_no AS requestNo, " +
            "v.leave_type_name_snapshot AS typeName, v.start_time AS startTime, v.end_time AS endTime, " +
            "v.duration_days AS days, v.leave_date AS leaveDate, v.period_slot AS periodSlot " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND v.start_time &lt; #{dayEnd} AND v.end_time &gt; #{dayStart} " +
            "AND r.student_id IN " +
            "<foreach collection='studentIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach>" +
            "</script>")
    List<Map<String, Object>> leavesByStudents(@Param("studentIds") List<Long> studentIds,
                                               @Param("dayStart") LocalDateTime dayStart,
                                               @Param("dayEnd") LocalDateTime dayEnd);

    /** 指定学生待审批申请（名册状态用）。 */
    @Select("<script>" +
            "SELECT r.student_id AS studentId, r.id AS requestId, r.request_no AS requestNo " +
            "FROM leave_request r " +
            "WHERE r.status = 'PENDING' AND r.student_id IN " +
            "<foreach collection='studentIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach>" +
            "</script>")
    List<Map<String, Object>> pendingByStudents(@Param("studentIds") List<Long> studentIds);
}
