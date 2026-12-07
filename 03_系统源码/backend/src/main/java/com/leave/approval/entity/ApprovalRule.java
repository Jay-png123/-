package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("approval_rule")
public class ApprovalRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private Long leaveTypeId;
    private Integer stepNo;
    private String approverRole;
    private Long approverUserId;
    private Integer visibleReason;
    private Integer visibleAttachment;
    private Integer enabled;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getLeaveTypeId() { return leaveTypeId; }
    public void setLeaveTypeId(Long leaveTypeId) { this.leaveTypeId = leaveTypeId; }
    public Integer getStepNo() { return stepNo; }
    public void setStepNo(Integer stepNo) { this.stepNo = stepNo; }
    public String getApproverRole() { return approverRole; }
    public void setApproverRole(String approverRole) { this.approverRole = approverRole; }
    public Long getApproverUserId() { return approverUserId; }
    public void setApproverUserId(Long approverUserId) { this.approverUserId = approverUserId; }
    public Integer getVisibleReason() { return visibleReason; }
    public void setVisibleReason(Integer visibleReason) { this.visibleReason = visibleReason; }
    public Integer getVisibleAttachment() { return visibleAttachment; }
    public void setVisibleAttachment(Integer visibleAttachment) { this.visibleAttachment = visibleAttachment; }
    public Integer getEnabled() { return enabled; }
    public void setEnabled(Integer enabled) { this.enabled = enabled; }
}
