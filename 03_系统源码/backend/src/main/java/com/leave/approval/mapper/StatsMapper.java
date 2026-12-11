package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 统计用的聚合查询：在数据库里 GROUP BY，避免把两万条申请全部读进内存。
 *
 * <p>口径：{@link com.leave.approval.common.LeaveTimeScope#SUBMITTED_AT}，
 * 全部按 {@code leave_request.created_at}（提交时间）归属区间，不按请假起止时间。
 */
public interface StatsMapper {

    @Select("<script>" +
            "SELECT r.status AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY r.status" +
            "</script>")
    List<Map<String, Object>> countByStatus(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                            @Param("collegeIds") List<Long> collegeIds);

    @Select("<script>" +
            "SELECT v.leave_type_name_snapshot AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY v.leave_type_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByType(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                          @Param("collegeIds") List<Long> collegeIds);

    /**
     * 班级分布：锚点用 class_id_snapshot（不按名称，避免重名/改名错位），
     * 同时返回班级名快照；top N 之外的班级由 Service 汇总为“其他 N 个班”。
     */
    @Select("<script>" +
            "SELECT v.class_id_snapshot AS classId, v.class_name_snapshot AS className, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "AND v.class_id_snapshot IS NOT NULL " +
            "GROUP BY v.class_id_snapshot, v.class_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> countByClass(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds);

    /** 统计明细：按班级/学生筛选的申请记录（履职字段，不含原因/去向/附件）。 */
    @Select("<script>" +
            "SELECT r.id AS requestId, r.request_no AS requestNo, r.status AS status, r.student_id AS studentId, " +
            "v.student_name_snapshot AS studentName, v.student_no_snapshot AS studentNo, " +
            "v.class_id_snapshot AS classId, v.class_name_snapshot AS className, " +
            "v.leave_type_name_snapshot AS leaveTypeName, v.start_time AS startTime, v.end_time AS endTime, " +
            "v.duration_days AS durationDays, r.created_at AS createdAt " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "<if test='classId != null'>AND v.class_id_snapshot = #{classId}</if> " +
            "<if test='studentId != null'>AND r.student_id = #{studentId}</if> " +
            "ORDER BY r.created_at DESC LIMIT #{limit} OFFSET #{offset}" +
            "</script>")
    List<Map<String, Object>> statsRequests(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds,
                                           @Param("classId") Long classId, @Param("studentId") Long studentId,
                                           @Param("limit") int limit, @Param("offset") int offset);

    /** 个人维度聚合：次数、总天数、假别构成、最近一次时间（不含原因/去向/附件）。 */
    @Select("<script>" +
            "SELECT COUNT(*) AS times, COALESCE(SUM(v.duration_days), 0) AS totalDays, " +
            "MAX(r.created_at) AS lastTime " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "AND r.student_id = #{studentId} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "</script>")
    Map<String, Object> studentSummary(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                       @Param("collegeIds") List<Long> collegeIds, @Param("studentId") Long studentId);

    /** 个人假别构成。 */
    @Select("<script>" +
            "SELECT v.leave_type_name_snapshot AS name, COUNT(*) AS count " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "AND r.student_id = #{studentId} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY v.leave_type_name_snapshot ORDER BY count DESC" +
            "</script>")
    List<Map<String, Object>> studentTypeBreakdown(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                    @Param("collegeIds") List<Long> collegeIds,
                                                    @Param("studentId") Long studentId);

    @Select("<script>" +
            "SELECT COUNT(*) AS total, COALESCE(SUM(v.duration_days), 0) AS totalDays " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if>" +
            "</script>")
    Map<String, Object> summary(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                @Param("collegeIds") List<Long> collegeIds);

    @Select("<script>" +
            "SELECT DATE(r.created_at) AS day, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY DATE(r.created_at) ORDER BY day" +
            "</script>")
    List<Map<String, Object>> countByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                         @Param("collegeIds") List<Long> collegeIds);
}
