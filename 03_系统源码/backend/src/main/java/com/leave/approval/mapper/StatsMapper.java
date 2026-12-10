package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 统计用的聚合查询：在数据库里 GROUP BY，避免把两万条申请全部读进内存。 */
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

    @Select("<script>" +
            "SELECT v.class_name_snapshot AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at &gt;= #{from} AND r.created_at &lt; #{to} " +
            "<if test='collegeIds != null and collegeIds.size() > 0'>" +
            "AND v.college_id_snapshot IN " +
            "<foreach collection='collegeIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" +
            "</if> " +
            "GROUP BY v.class_name_snapshot ORDER BY count DESC LIMIT 50" +
            "</script>")
    List<Map<String, Object>> countByClass(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                           @Param("collegeIds") List<Long> collegeIds);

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
