package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.LeaveRequest;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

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
}

