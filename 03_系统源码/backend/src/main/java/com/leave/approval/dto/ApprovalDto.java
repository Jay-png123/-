package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ApprovalDto {

    /** APPROVE / REJECT / RETURN */
    @NotBlank(message = "审批动作不能为空")
    private String action;

    @Size(max = 1000, message = "审批意见不能超过 1000 字")
    private String comment;

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
