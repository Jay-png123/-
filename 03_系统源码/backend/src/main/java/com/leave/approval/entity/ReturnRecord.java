package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 返校销假当前记录（目标模型 return_record，对齐 DDL v1.3）。
 * 双阶段：学生确认（student_* 字段）+ 辅导员核验（counselor_* 字段），version 用于乐观锁。
 */
@TableName("return_record")
public class ReturnRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private String status;
    private String verificationMode;
    private LocalDateTime studentReportedReturnTime;
    private Long studentConfirmedBy;
    private LocalDateTime studentConfirmedAt;
    private LocalDateTime actualReturnTime;
    private String verificationResult;
    private Long counselorId;
    private LocalDateTime counselorVerifiedAt;
    private String studentNote;
    private String counselorNote;
    private Long createdBy;
    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getVerificationMode() { return verificationMode; }
    public void setVerificationMode(String verificationMode) { this.verificationMode = verificationMode; }
    public LocalDateTime getStudentReportedReturnTime() { return studentReportedReturnTime; }
    public void setStudentReportedReturnTime(LocalDateTime studentReportedReturnTime) { this.studentReportedReturnTime = studentReportedReturnTime; }
    public Long getStudentConfirmedBy() { return studentConfirmedBy; }
    public void setStudentConfirmedBy(Long studentConfirmedBy) { this.studentConfirmedBy = studentConfirmedBy; }
    public LocalDateTime getStudentConfirmedAt() { return studentConfirmedAt; }
    public void setStudentConfirmedAt(LocalDateTime studentConfirmedAt) { this.studentConfirmedAt = studentConfirmedAt; }
    public LocalDateTime getActualReturnTime() { return actualReturnTime; }
    public void setActualReturnTime(LocalDateTime actualReturnTime) { this.actualReturnTime = actualReturnTime; }
    public String getVerificationResult() { return verificationResult; }
    public void setVerificationResult(String verificationResult) { this.verificationResult = verificationResult; }
    public Long getCounselorId() { return counselorId; }
    public void setCounselorId(Long counselorId) { this.counselorId = counselorId; }
    public LocalDateTime getCounselorVerifiedAt() { return counselorVerifiedAt; }
    public void setCounselorVerifiedAt(LocalDateTime counselorVerifiedAt) { this.counselorVerifiedAt = counselorVerifiedAt; }
    public String getStudentNote() { return studentNote; }
    public void setStudentNote(String studentNote) { this.studentNote = studentNote; }
    public String getCounselorNote() { return counselorNote; }
    public void setCounselorNote(String counselorNote) { this.counselorNote = counselorNote; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
