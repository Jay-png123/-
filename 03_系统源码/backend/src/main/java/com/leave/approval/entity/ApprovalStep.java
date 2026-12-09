package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 审批节点（目标模型 approval_step，对齐 DDL v1.3）。按轮次 + 节点序号定位当前待办。 */
@TableName("approval_step")
public class ApprovalStep {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Long revisionId;
    private Integer roundNo;
    private Integer stepNo;
    private Long ruleId;
    private Integer ruleSetVersion;
    private Long approverRoleId;
    private String approverRoleCodeSnapshot;
    private Long assignedUserId;
    private String action;
    private String comment;
    private Integer visibleReason;
    private Integer visibleAttachment;
    private LocalDateTime assignedAt;
    private LocalDateTime actedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Long getRevisionId() { return revisionId; }
    public void setRevisionId(Long revisionId) { this.revisionId = revisionId; }
    public Integer getRoundNo() { return roundNo; }
    public void setRoundNo(Integer roundNo) { this.roundNo = roundNo; }
    public Integer getStepNo() { return stepNo; }
    public void setStepNo(Integer stepNo) { this.stepNo = stepNo; }
    public Long getRuleId() { return ruleId; }
    public void setRuleId(Long ruleId) { this.ruleId = ruleId; }
    public Integer getRuleSetVersion() { return ruleSetVersion; }
    public void setRuleSetVersion(Integer ruleSetVersion) { this.ruleSetVersion = ruleSetVersion; }
    public Long getApproverRoleId() { return approverRoleId; }
    public void setApproverRoleId(Long approverRoleId) { this.approverRoleId = approverRoleId; }
    public String getApproverRoleCodeSnapshot() { return approverRoleCodeSnapshot; }
    public void setApproverRoleCodeSnapshot(String approverRoleCodeSnapshot) { this.approverRoleCodeSnapshot = approverRoleCodeSnapshot; }
    public Long getAssignedUserId() { return assignedUserId; }
    public void setAssignedUserId(Long assignedUserId) { this.assignedUserId = assignedUserId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getVisibleReason() { return visibleReason; }
    public void setVisibleReason(Integer visibleReason) { this.visibleReason = visibleReason; }
    public Integer getVisibleAttachment() { return visibleAttachment; }
    public void setVisibleAttachment(Integer visibleAttachment) { this.visibleAttachment = visibleAttachment; }
    public LocalDateTime getAssignedAt() { return assignedAt; }
    public void setAssignedAt(LocalDateTime assignedAt) { this.assignedAt = assignedAt; }
    public LocalDateTime getActedAt() { return actedAt; }
    public void setActedAt(LocalDateTime actedAt) { this.actedAt = actedAt; }
}
