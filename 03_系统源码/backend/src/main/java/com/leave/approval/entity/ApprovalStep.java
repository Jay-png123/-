package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("approval_step")
public class ApprovalStep {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Integer stepNo;
    private Long approverId;
    private String action;
    private String comment;
    private Integer visibleReason;
    private Integer visibleAttachment;
    private LocalDateTime actedAt;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Integer getStepNo() { return stepNo; }
    public void setStepNo(Integer stepNo) { this.stepNo = stepNo; }
    public Long getApproverId() { return approverId; }
    public void setApproverId(Long approverId) { this.approverId = approverId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getVisibleReason() { return visibleReason; }
    public void setVisibleReason(Integer visibleReason) { this.visibleReason = visibleReason; }
    public Integer getVisibleAttachment() { return visibleAttachment; }
    public void setVisibleAttachment(Integer visibleAttachment) { this.visibleAttachment = visibleAttachment; }
    public LocalDateTime getActedAt() { return actedAt; }
    public void setActedAt(LocalDateTime actedAt) { this.actedAt = actedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
