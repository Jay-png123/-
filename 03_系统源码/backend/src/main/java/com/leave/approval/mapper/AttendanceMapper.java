package com.leave.approval.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface AttendanceMapper {

    /**
     * 考勤人员按日期查询职责班级内的请假状态与有效时间；不查原因、不查附件。
     *
     * <p>口径：{@link com.leave.approval.common.LeaveTimeScope#LEAVE_PERIOD}，
     * 按起止时间与当日区间重叠判断（{@code start_time < dayEnd AND end_time > dayStart}）。
     */
    @Select("<script>" +
            "SELECT r.id AS requestId, r.request_no AS requestNo, " +
            "v.student_name_snapshot AS studentName, v.student_no_snapshot AS studentNo, " +
            "v.class_name_snapshot AS className, v.leave_type_name_snapshot AS leaveTypeName, " +
            "v.start_time AS startTime, v.end_time AS endTime, r.status AS status " +
            "FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE r.status IN ('APPROVED', 'ON_LEAVE', 'COMPLETED', 'ARCHIVED') " +
            "AND v.start_time &lt; #{dayEnd} AND v.end_time &gt; #{dayStart} " +
            "AND v.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> " +
            "ORDER BY v.start_time ASC, r.id ASC" +
            "</script>")
    List<Map<String, Object>> selectByClasses(@Param("classIds") List<Long> classIds,
                                              @Param("dayStart") LocalDateTime dayStart,
                                              @Param("dayEnd") LocalDateTime dayEnd);
}
