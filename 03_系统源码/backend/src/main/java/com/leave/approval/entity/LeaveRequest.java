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
    public LocalDateTime getArchivedAt() { return archivedAt; }
    public void setArchivedAt(LocalDateTime archivedAt) { this.archivedAt = archivedAt; }
    public Long getArchivedBy() { return archivedBy; }
    public void setArchivedBy(Long archivedBy) { this.archivedBy = archivedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
