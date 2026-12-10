package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.LeaveRequest;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface LeaveRequestMapper extends BaseMapper<LeaveRequest> {

    /**
     * 已批准且已到开始时间、尚未结束的申请 ID，按开始时间升序。
     * 在 SQL 内完成时间过滤，避免“历史已结束的 APPROVED 记录”长期占用 limit 名额。
     */
    @Select("SELECT r.id FROM leave_request r " +
            "JOIN leave_request_revision v ON v.request_id = r.id " +
            "  AND v.revision_no = r.current_revision_no " +
            "WHERE r.status = 'APPROVED' " +
            "AND v.start_time <= #{now} AND v.end_time > #{now} " +
            "ORDER BY v.start_time ASC, r.id ASC " +
            "LIMIT #{limit}")
    List<Long> selectPromotable(@Param("now") LocalDateTime now, @Param("limit") int limit);
}

