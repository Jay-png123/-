package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 审批规则（目标模型 approval_rule，对齐 DDL v1.3）。
 * 按请假自然日区间路由：min_days/min_inclusive/max_days/max_inclusive 决定区间，
 * route_kind=APPROVAL 走 approver_role_id；route_kind=SUSPENSION_REFERRAL 转 target_process_code。
 */
@TableName("approval_rule")
public class ApprovalRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer ruleSetVersion;
    private Long leaveTypeId;
    private Integer minDays;
    private Integer minInclusive;
    private Integer maxDays;
    private Integer maxInclusive;
    private String routeKind;
    private Long approverRoleId;
    private String targetProcessCode;
    private Integer visibleReason;
    private Integer visibleAttachment;
    private Integer enabled;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getRuleSetVersion() { return ruleSetVersion; }
    public void setRuleSetVersion(Integer ruleSetVersion) { this.ruleSetVersion = ruleSetVersion; }
    public Long getLeaveTypeId() { return leaveTypeId; }
    public void setLeaveTypeId(Long leaveTypeId) { this.leaveTypeId = leaveTypeId; }
    public Integer getMinDays() { return minDays; }
    public void setMinDays(Integer minDays) { this.minDays = minDays; }
    public Integer getMinInclusive() { return minInclusive; }
    public void setMinInclusive(Integer minInclusive) { this.minInclusive = minInclusive; }
    public Integer getMaxDays() { return maxDays; }
    public void setMaxDays(Integer maxDays) { this.maxDays = maxDays; }
    public Integer getMaxInclusive() { return maxInclusive; }
    public void setMaxInclusive(Integer maxInclusive) { this.maxInclusive = maxInclusive; }
    public String getRouteKind() { return routeKind; }
    public void setRouteKind(String routeKind) { this.routeKind = routeKind; }
    public Long getApproverRoleId() { return approverRoleId; }
    public void setApproverRoleId(Long approverRoleId) { this.approverRoleId = approverRoleId; }
    public String getTargetProcessCode() { return targetProcessCode; }
    public void setTargetProcessCode(String targetProcessCode) { this.targetProcessCode = targetProcessCode; }
    public Integer getVisibleReason() { return visibleReason; }
    public void setVisibleReason(Integer visibleReason) { this.visibleReason = visibleReason; }
    public Integer getVisibleAttachment() { return visibleAttachment; }
    public void setVisibleAttachment(Integer visibleAttachment) { this.visibleAttachment = visibleAttachment; }
    public Integer getEnabled() { return enabled; }
    public void setEnabled(Integer enabled) { this.enabled = enabled; }
    public LocalDateTime getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDateTime effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public LocalDateTime getEffectiveTo() { return effectiveTo; }
    public void setEffectiveTo(LocalDateTime effectiveTo) { this.effectiveTo = effectiveTo; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
