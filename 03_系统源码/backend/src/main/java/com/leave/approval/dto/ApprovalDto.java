package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;

public class ApprovalDto {

    /** APPROVE / REJECT / RETURN */
    @NotBlank(message = "审批动作不能为空")
    private String action;

    private String comment;

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
