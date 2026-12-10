package com.leave.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leave.approval.entity.ApprovalStep;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ApprovalStepMapper extends BaseMapper<ApprovalStep> {

    /**
     * 只取当前节点的待处理步骤，并限定申请仍处于 PENDING。
     * 避免把“未来节点 / 已撤销 / 已退回”的历史开放节点全部读入内存。
     */
    @Select("SELECT s.* FROM approval_step s " +
            "JOIN leave_request r ON r.id = s.request_id " +
            "WHERE r.status = 'PENDING' " +
            "AND s.round_no = r.current_round_no " +
            "AND s.step_no = r.current_step_no " +
            "AND s.action IS NULL")
    List<ApprovalStep> selectCurrentOpen();
}

