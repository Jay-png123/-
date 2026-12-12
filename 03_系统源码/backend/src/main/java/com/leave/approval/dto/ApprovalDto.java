package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ApprovalDto {

    /** APPROVE / REJECT / RETURN */
    @NotBlank(message = "审批动作不能为空")
    private String action;

    @Size(max = 1000, message = "审批意见不能超过 1000 字")
    private String comment;

    /**
     * 退回目标层级，仅 action=RETURN 时有效。
     *
     * <p>null 或 0：退回到发起人补充材料，重新提交后从第 1 级重新审批（默认）。
     * N≥1：退回到第 N 级审批节点，重新提交后从第 N 级开始重审，
     * 第 1..N-1 级沿用上一轮审批结果。
     *
     * <p>目标必须小于当前节点且该级在当前轮次已审批通过，否则后端拒绝。
     */
    private Integer returnTargetLevel;

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getReturnTargetLevel() { return returnTargetLevel; }
    public void setReturnTargetLevel(Integer returnTargetLevel) { this.returnTargetLevel = returnTargetLevel; }
}
