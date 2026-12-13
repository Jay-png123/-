package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.ReturnRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

public interface ReturnRecordMapper extends BaseMapper<ReturnRecord> {

    String FILTERS = " <if test='typeName != null and typeName != \"\"'>AND t.name = #{typeName}</if> " +
            "<if test='className != null and className != \"\"'>AND c.name = #{className}</if> " +
            "<if test='requestId != null'>AND req.id = #{requestId}</if> ";

    /**
     * 辅导员销假待办：只返回本人所带班级、已有学生确认、待核验或跟进中的记录。
     * 班级范围由调用方从 user_class_scope 解析后传入，SQL 内不做角色推断。
     */
    @Select("<script>" +
            "SELECT r.id AS recordId, r.request_id AS requestId, req.request_no AS requestNo, " +
            "u.real_name AS studentName, u.student_no AS studentNo, c.name AS className, " +
            "t.name AS leaveTypeName, rev.start_time AS leaveStartTime, rev.end_time AS leaveEndTime, " +
            "r.student_reported_return_time AS studentReportedReturnTime, " +
            "r.student_confirmed_at AS studentConfirmedAt, r.status AS checkInStatus, " +
            "r.verification_result AS latestVerificationResult, r.counselor_note AS latestCounselorNote " +
            "FROM return_record r " +
            "JOIN leave_request req ON req.id = r.request_id " +
            "JOIN leave_request_revision rev ON rev.request_id = req.id " +
            "     AND rev.revision_no = req.current_revision_no " +
            "JOIN sys_user u ON u.id = req.student_id " +
            "JOIN org_class c ON c.id = rev.class_id_snapshot " +
            "LEFT JOIN leave_type t ON t.id = rev.leave_type_id " +
            "WHERE req.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND r.status IN ('WAITING_COUNSELOR', 'FOLLOW_UP') " +
            "AND r.verification_mode = 'STUDENT_AND_COUNSELOR' " +
            "AND r.student_confirmed_at IS NOT NULL " +
            "AND r.student_confirmed_by = req.student_id " +
            "AND rev.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> " + FILTERS +
            "ORDER BY r.student_confirmed_at ASC, r.id ASC " +
            "LIMIT #{offset}, #{pageSize}" +
            "</script>")
    List<Map<String, Object>> selectCheckInPending(@Param("classIds") List<Long> classIds,
                                                    @Param("offset") long offset,
                                                    @Param("pageSize") int pageSize, @Param("typeName") String typeName,
                                                 @Param("className") String className, @Param("requestId") Long requestId);

    /** 销假待办总数，条件与列表查询一致。 */
    @Select("<script>" +
            "SELECT COUNT(*) " +
            "FROM return_record r " +
            "JOIN leave_request req ON req.id = r.request_id " +
            "JOIN leave_request_revision rev ON rev.request_id = req.id " +
            "     AND rev.revision_no = req.current_revision_no " +
            "JOIN sys_user u ON u.id = req.student_id " +
            "JOIN org_class c ON c.id = rev.class_id_snapshot " +
            "LEFT JOIN leave_type t ON t.id = rev.leave_type_id " +
            "WHERE req.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND r.status IN ('WAITING_COUNSELOR', 'FOLLOW_UP') " +
            "AND r.verification_mode = 'STUDENT_AND_COUNSELOR' " +
            "AND r.student_confirmed_at IS NOT NULL " +
            "AND r.student_confirmed_by = req.student_id " +
            "AND rev.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" + FILTERS +
            "</script>")
    long countCheckInPending(@Param("classIds") List<Long> classIds, @Param("typeName") String typeName,
                             @Param("className") String className, @Param("requestId") Long requestId);

    /**
     * 待销假：假期已结束、但学生尚未确认返校的申请。
     *
     * <p>这类记录还没有 return_record 行，因此不能从销假表出发查询；
     * 单独按“假期结束 + 无确认记录”筛出来，供辅导员催办。
     */
    @Select("<script>" +
            "SELECT req.id AS requestId, req.request_no AS requestNo, " +
            "u.real_name AS studentName, u.student_no AS studentNo, c.name AS className, " +
            "t.name AS leaveTypeName, rev.start_time AS leaveStartTime, rev.end_time AS leaveEndTime, " +
            "rev.duration_days AS days, DATEDIFF(NOW(), rev.end_time) AS overdueDays " +
            "FROM leave_request req " +
            "JOIN leave_request_revision rev ON rev.request_id = req.id " +
            "     AND rev.revision_no = req.current_revision_no " +
            "JOIN sys_user u ON u.id = req.student_id " +
            "JOIN org_class c ON c.id = rev.class_id_snapshot " +
            "LEFT JOIN leave_type t ON t.id = rev.leave_type_id " +
            "WHERE req.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND rev.off_campus = 'YES' " +
            "AND rev.end_time &lt;= DATE_SUB(NOW(3), INTERVAL 3 DAY) " +
            "AND NOT EXISTS (SELECT 1 FROM return_record rr " +
            "                WHERE rr.request_id = req.id AND rr.student_confirmed_at IS NOT NULL) " +
            "AND rev.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> " + FILTERS +
            "ORDER BY rev.end_time ASC, req.id ASC " +
            "LIMIT #{offset}, #{pageSize}" +
            "</script>")
    List<Map<String, Object>> selectCheckInOverdue(@Param("classIds") List<Long> classIds,
                                                   @Param("offset") long offset,
                                                   @Param("pageSize") int pageSize, @Param("typeName") String typeName,
                                                 @Param("className") String className, @Param("requestId") Long requestId);

    @Select("<script>" +
            "SELECT COUNT(*) " +
            "FROM leave_request req " +
            "JOIN leave_request_revision rev ON rev.request_id = req.id " +
            "     AND rev.revision_no = req.current_revision_no " +
            "JOIN sys_user u ON u.id = req.student_id " +
            "JOIN org_class c ON c.id = rev.class_id_snapshot " +
            "LEFT JOIN leave_type t ON t.id = rev.leave_type_id " +
            "WHERE req.status IN ('APPROVED', 'ON_LEAVE') " +
            "AND rev.off_campus = 'YES' " +
            "AND rev.end_time &lt;= DATE_SUB(NOW(3), INTERVAL 3 DAY) " +
            "AND NOT EXISTS (SELECT 1 FROM return_record rr " +
            "                WHERE rr.request_id = req.id AND rr.student_confirmed_at IS NOT NULL) " +
            "AND rev.class_id_snapshot IN " +
            "<foreach collection='classIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>" + FILTERS +
            "</script>")
    long countCheckInOverdue(@Param("classIds") List<Long> classIds, @Param("typeName") String typeName,
                             @Param("className") String className, @Param("requestId") Long requestId);
}
