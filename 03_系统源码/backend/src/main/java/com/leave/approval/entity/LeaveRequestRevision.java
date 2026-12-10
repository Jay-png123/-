package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 请假申请提交内容版本快照（目标模型 leave_request_revision，对齐 DDL v1.3）。
 * 不可变：重新提交时新增版本行，不覆盖历史版本。
 */
@TableName("leave_request_revision")
public class LeaveRequestRevision {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Integer revisionNo;
    private String studentNameSnapshot;
    private String studentNoSnapshot;
    private Long collegeIdSnapshot;
    private String collegeNameSnapshot;
    private Long classIdSnapshot;
    private String classNameSnapshot;
    private Long leaveTypeId;
    private String leaveTypeCodeSnapshot;
    private String leaveTypeNameSnapshot;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    /** 请假日期（对齐页面选择的日历日）。 */
    private LocalDate leaveDate;
    /** 班次：MORNING / AFTERNOON / EVENING。 */
    private String periodSlot;
    private Integer durationDays;
    private String durationPolicyVersion;
    private Integer periodCount;
    private Integer scheduleMissing;
    /** 请假课程（对齐学校请假单的“请假课程”栏，自由文本，可为空）。 */
    private String leaveCourses;
    /** 是否离校：YES / NO。 */
    private String offCampus;
    private LocalDateTime departureTime;
    private LocalDateTime plannedReturnTime;
    private String destination;
    private byte[] reasonCiphertext;
    private byte[] reasonNonce;
    private String reasonKeyVersion;
    private Long submittedBy;
    private LocalDateTime submittedAt;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Integer getRevisionNo() { return revisionNo; }
    public void setRevisionNo(Integer revisionNo) { this.revisionNo = revisionNo; }
    public String getStudentNameSnapshot() { return studentNameSnapshot; }
    public void setStudentNameSnapshot(String studentNameSnapshot) { this.studentNameSnapshot = studentNameSnapshot; }
    public String getStudentNoSnapshot() { return studentNoSnapshot; }
    public void setStudentNoSnapshot(String studentNoSnapshot) { this.studentNoSnapshot = studentNoSnapshot; }
    public Long getCollegeIdSnapshot() { return collegeIdSnapshot; }
    public void setCollegeIdSnapshot(Long collegeIdSnapshot) { this.collegeIdSnapshot = collegeIdSnapshot; }
    public String getCollegeNameSnapshot() { return collegeNameSnapshot; }
    public void setCollegeNameSnapshot(String collegeNameSnapshot) { this.collegeNameSnapshot = collegeNameSnapshot; }
    public Long getClassIdSnapshot() { return classIdSnapshot; }
    public void setClassIdSnapshot(Long classIdSnapshot) { this.classIdSnapshot = classIdSnapshot; }
    public String getClassNameSnapshot() { return classNameSnapshot; }
    public void setClassNameSnapshot(String classNameSnapshot) { this.classNameSnapshot = classNameSnapshot; }
    public Long getLeaveTypeId() { return leaveTypeId; }
    public void setLeaveTypeId(Long leaveTypeId) { this.leaveTypeId = leaveTypeId; }
    public String getLeaveTypeCodeSnapshot() { return leaveTypeCodeSnapshot; }
    public void setLeaveTypeCodeSnapshot(String leaveTypeCodeSnapshot) { this.leaveTypeCodeSnapshot = leaveTypeCodeSnapshot; }
    public String getLeaveTypeNameSnapshot() { return leaveTypeNameSnapshot; }
    public void setLeaveTypeNameSnapshot(String leaveTypeNameSnapshot) { this.leaveTypeNameSnapshot = leaveTypeNameSnapshot; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }
    public LocalDate getLeaveDate() { return leaveDate; }
    public void setLeaveDate(LocalDate leaveDate) { this.leaveDate = leaveDate; }
    public String getPeriodSlot() { return periodSlot; }
    public void setPeriodSlot(String periodSlot) { this.periodSlot = periodSlot; }
    public Integer getDurationDays() { return durationDays; }
    public void setDurationDays(Integer durationDays) { this.durationDays = durationDays; }
    public String getDurationPolicyVersion() { return durationPolicyVersion; }
    public void setDurationPolicyVersion(String durationPolicyVersion) { this.durationPolicyVersion = durationPolicyVersion; }
    public Integer getScheduleMissing() { return scheduleMissing; }
    public void setScheduleMissing(Integer scheduleMissing) { this.scheduleMissing = scheduleMissing; }

    public Integer getPeriodCount() { return periodCount; }
    public void setPeriodCount(Integer periodCount) { this.periodCount = periodCount; }
    public String getLeaveCourses() { return leaveCourses; }
    public void setLeaveCourses(String leaveCourses) { this.leaveCourses = leaveCourses; }
    public String getOffCampus() { return offCampus; }
    public void setOffCampus(String offCampus) { this.offCampus = offCampus; }
    public LocalDateTime getDepartureTime() { return departureTime; }
    public void setDepartureTime(LocalDateTime departureTime) { this.departureTime = departureTime; }
    public LocalDateTime getPlannedReturnTime() { return plannedReturnTime; }
    public void setPlannedReturnTime(LocalDateTime plannedReturnTime) { this.plannedReturnTime = plannedReturnTime; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public byte[] getReasonCiphertext() { return reasonCiphertext; }
    public void setReasonCiphertext(byte[] reasonCiphertext) { this.reasonCiphertext = reasonCiphertext; }
    public byte[] getReasonNonce() { return reasonNonce; }
    public void setReasonNonce(byte[] reasonNonce) { this.reasonNonce = reasonNonce; }
    public String getReasonKeyVersion() { return reasonKeyVersion; }
    public void setReasonKeyVersion(String reasonKeyVersion) { this.reasonKeyVersion = reasonKeyVersion; }
    public Long getSubmittedBy() { return submittedBy; }
    public void setSubmittedBy(Long submittedBy) { this.submittedBy = submittedBy; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
