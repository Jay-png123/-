package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 统计用的聚合查询：在数据库里 GROUP BY，避免把两万条申请全部读进内存。 */
public interface StatsMapper {

    @Select("SELECT r.status AS name, COUNT(*) AS count FROM leave_request r " +
            "WHERE r.created_at >= #{from} AND r.created_at < #{to} GROUP BY r.status")
    List<Map<String, Object>> countByStatus(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("SELECT v.leave_type_name_snapshot AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at >= #{from} AND r.created_at < #{to} " +
            "GROUP BY v.leave_type_name_snapshot ORDER BY count DESC")
    List<Map<String, Object>> countByType(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("SELECT v.class_name_snapshot AS name, COUNT(*) AS count FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at >= #{from} AND r.created_at < #{to} " +
            "GROUP BY v.class_name_snapshot ORDER BY count DESC LIMIT 50")
    List<Map<String, Object>> countByClass(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("SELECT COUNT(*) AS total, COALESCE(SUM(v.duration_days), 0) AS totalDays FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id AND v.revision_no = r.current_revision_no " +
            "WHERE r.created_at >= #{from} AND r.created_at < #{to}")
    Map<String, Object> summary(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
