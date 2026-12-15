package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.LeaveRequest;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface LeaveRequestMapper extends BaseMapper<LeaveRequest> {

    /**
     * 已批准且已到开始时间的申请 ID，按开始时间升序。
     *
     * <p>不限定 {@code end_time > now}：审批跨过请假开始时间、或假期已整体结束时，
     * 这类单同样要进入 ON_LEAVE，否则会永久停在 APPROVED，既不销假也不进逾期列表。
     * 不离校申请由 {@link #selectAutoFinishable} 直接办结，不会被误判为待销假。
     */
    @Select("SELECT r.id FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE r.status = 'APPROVED' " +
            "AND v.start_time <= #{now} " +
            "ORDER BY v.start_time ASC, r.id ASC " +
            "LIMIT #{limit}")
    List<Long> selectPromotable(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /**
     * 不离校申请（off_campus=NO）：已到结束时间、仍在审批通过/休假中状态，无需销假，
     * 可由系统自动办结为 COMPLETED。
     */
    @Select("SELECT r.id FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND v.off_campus = 'NO' AND v.end_time <= #{now} " +
            "ORDER BY v.end_time ASC, r.id ASC " +
            "LIMIT #{limit}")
    List<Long> selectAutoFinishable(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /**
     * 学生本人近期申请（含当前版本的原因密文），供"审批相似提示"做本人纵向对比。
     *
     * <p>只取当前版本（{@code revision_no = current_revision_no}），按提交时间倒序取前 N 条；
     * 返回 Map 而非实体，是因为该查询以"比对流水"为粒度，不参与 MyBatis-Plus 实体缓存。
     * 解密与相似度计算在服务端完成，密文字段不得透出接口层。
     */
    @Select("SELECT r.id AS requestId, r.request_no AS requestNo, r.status AS status, " +
            "r.created_at AS createdAt, v.revision_no AS revisionNo, " +
            "v.leave_type_name_snapshot AS typeName, v.start_time AS startTime, v.end_time AS endTime, " +
            "v.reason_ciphertext AS reasonCiphertext, v.reason_nonce AS reasonNonce, " +
            "v.reason_key_version AS reasonKeyVersion " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE r.student_id = #{studentId} AND r.id <> #{excludeRequestId} " +
            "AND r.created_at >= #{from} " +
            "ORDER BY r.created_at DESC, r.id DESC " +
            "LIMIT #{limit}")
    List<Map<String, Object>> selectOwnRecentReasons(@Param("studentId") Long studentId,
                                                     @Param("excludeRequestId") Long excludeRequestId,
                                                     @Param("from") LocalDateTime from,
                                                     @Param("limit") int limit);

    /**
     * 同班同学近期申请（不含本人），含当前版本原因密文。
     *
     * <p>注意隐私边界：本查询只是服务端比对的候选集取数入口，
     * 接口层只输出相似度分值与脱敏元信息（假别/时间/状态/单号），
     * 原因明文与同学姓名永远不出服务。
     */
    @Select("SELECT r.id AS requestId, r.request_no AS requestNo, r.status AS status, " +
            "r.created_at AS createdAt, v.revision_no AS revisionNo, " +
            "v.leave_type_name_snapshot AS typeName, v.start_time AS startTime, v.end_time AS endTime, " +
            "v.reason_ciphertext AS reasonCiphertext, v.reason_nonce AS reasonNonce, " +
            "v.reason_key_version AS reasonKeyVersion " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE v.class_id_snapshot = #{classId} AND r.student_id <> #{studentId} " +
            "AND r.id <> #{excludeRequestId} AND r.created_at >= #{from} " +
            "ORDER BY r.created_at DESC, r.id DESC " +
            "LIMIT #{limit}")
    List<Map<String, Object>> selectClassRecentReasons(@Param("classId") Long classId,
                                                       @Param("studentId") Long studentId,
                                                       @Param("excludeRequestId") Long excludeRequestId,
                                                       @Param("from") LocalDateTime from,
                                                       @Param("limit") int limit);

    /**
     * 班级本学期逐生请假聚合（次数/总天数/总节数），供"个人 vs 班级对比"。
     *
     * <p>口径：只统计<b>已批准的请假</b>（APPROVED / ON_LEAVE / COMPLETED），以当前版本为准，
     * 起始时间落在学期起点之后。没请过假的同学不在此结果里。
     * 本查询只输出聚合值，不含任何单据明细或原因——对比功能天然不需要。
     *
     * <p>为什么不用"排除 REVOKED/REJECTED"的宽口径：待审（PENDING）、被退回（RETURNED）、
     * 转教务处线下办理（REFERRED）都不是"本学期已发生的请假"，若算进均值，
     * 页面写"已批准"却把还在审批中的单子算进去，学生看到的天数会被未定案的单据抬高。
     */
    @Select("SELECT r.student_id AS studentId, COUNT(*) AS cnt, " +
            "COALESCE(SUM(v.duration_days), 0) AS totalDays, " +
            "COALESCE(SUM(v.period_count), 0) AS totalPeriods " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE v.class_id_snapshot = #{classId} " +
            "AND r.status IN ('APPROVED', 'ON_LEAVE', 'COMPLETED') " +
            "AND v.start_time >= #{from} " +
            "GROUP BY r.student_id")
    List<Map<String, Object>> selectClassTermAggregates(@Param("classId") Long classId,
                                                        @Param("from") java.time.LocalDate from);

    /**
     * 班级在册学生数：通过 user_class_scope + sys_user_role + sys_role 解析"学生身份且班级生效中"。
     *
     * <p>不查 sys_user.class_id——那是 enrich 出来的运行时视图（exist=false），不是物理列；
     * 分母必须与"学生请假记录按 class_id_snapshot 聚合"的口径一致，都落在班级维度上。
     */
    @Select("SELECT COUNT(DISTINCT ur.user_id) " +
            "FROM user_class_scope s " +
            "JOIN sys_user_role ur ON ur.id = s.user_role_id " +
            "  AND ur.effective_from <= #{now} " +
            "  AND (ur.effective_to IS NULL OR ur.effective_to > #{now}) " +
            "JOIN sys_role ro ON ro.id = ur.role_id AND ro.enabled = 1 " +
            "JOIN sys_user su ON su.id = ur.user_id AND su.enabled = 1 " +
            "WHERE s.class_id = #{classId} AND ro.role_code = 'STUDENT' " +
            "AND s.effective_from <= #{now} " +
            "AND (s.effective_to IS NULL OR s.effective_to > #{now})")
    long countClassStudents(@Param("classId") Long classId, @Param("now") LocalDateTime now);
}

