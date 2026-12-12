package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 请假申请主记录（目标模型 leave_request，对齐 DDL v1.3）。
 * 业务内容（时间、原因、节数、组织快照）全部在 leave_request_revision，
 * 主表只保留流程状态与当前版本指针。
 */
@TableName("leave_request")
public class LeaveRequest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String requestNo;
    private Long studentId;
    private Long parentRequestId;
    private Integer currentRevisionNo;
    private String status;
    private Integer currentRoundNo;
    private Integer currentStepNo;
    /**
     * 退回目标层级（中国式审批语义：退回并指定节点）。
     *
     * <p>审批人执行 RETURN 时写入：null 或 0 表示「退回到发起人补充材料」，
     * 学生重新提交后从第 1 级重新审批；N≥1 表示「退回到第 N 级」，
     * 学生重新提交后从第 N 级开始重审，第 1..N-1 级沿用上一轮结果。
     *
     * <p>该字段是 RETURN 与 resubmit 之间的待消费指令，被 resubmit 消费后清空。
     */
    private Integer returnTargetLevel;
    private LocalDateTime archivedAt;
    private Long archivedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRequestNo() { return requestNo; }
    public void setRequestNo(String requestNo) { this.requestNo = requestNo; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public Long getParentRequestId() { return parentRequestId; }
    public void setParentRequestId(Long parentRequestId) { this.parentRequestId = parentRequestId; }
    public Integer getCurrentRevisionNo() { return currentRevisionNo; }
    public void setCurrentRevisionNo(Integer currentRevisionNo) { this.currentRevisionNo = currentRevisionNo; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getCurrentRoundNo() { return currentRoundNo; }
    public void setCurrentRoundNo(Integer currentRoundNo) { this.currentRoundNo = currentRoundNo; }
    public Integer getCurrentStepNo() { return currentStepNo; }
    public void setCurrentStepNo(Integer currentStepNo) { this.currentStepNo = currentStepNo; }
    public Integer getReturnTargetLevel() { return returnTargetLevel; }
    public void setReturnTargetLevel(Integer returnTargetLevel) { this.returnTargetLevel = returnTargetLevel; }
    public LocalDateTime getArchivedAt() { return archivedAt; }
    public void setArchivedAt(LocalDateTime archivedAt) { this.archivedAt = archivedAt; }
    public Long getArchivedBy() { return archivedBy; }
    public void setArchivedBy(Long archivedBy) { this.archivedBy = archivedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
