package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class LeaveRequestDto {

    @NotNull(message = "假别不能为空")
    private Long leaveTypeId;

    /** 请假日期；服务端按固定班次换算为开始/结束时间。 */
    @NotNull(message = "请假日期不能为空")
    private LocalDate leaveDate;

    /** 班次：MORNING / AFTERNOON / EVENING。 */
    @NotBlank(message = "请假时段不能为空")
    private String periodSlot;

    @NotBlank(message = "请假原因不能为空")
    @Size(max = 500, message = "请假原因不能超过 500 字")
    private String reason;

    /** 是否离校：YES / NO。 */
    @NotBlank(message = "请选择是否离校")
    private String offCampus;

    /** 离校时间；仅 offCampus=YES 时必填。 */
    private LocalDateTime departureTime;

    /** 返校时间；仅 offCampus=YES 时必填。 */
    private LocalDateTime plannedReturnTime;

    /** 外出地点/去向；仅 offCampus=YES 时必填。 */
    @Size(max = 200, message = "外出地点不能超过 200 字")
    private String destination;

    /** 续假时关联的原申请ID，首次申请为空。 */
    private Long parentId;

    /** 课表节次数与课程名称由服务端按课表自动计算，该字段仅为兼容保留，传入值会被忽略。 */
    private Integer periodCount;

    /** 兼容保留字段，实际以服务端按课表汇总的结果为准。 */
    @Size(max = 500, message = "请假课程不能超过 500 字")
    private String leaveCourses;

    public Long getLeaveTypeId() { return leaveTypeId; }
    public void setLeaveTypeId(Long leaveTypeId) { this.leaveTypeId = leaveTypeId; }
    public LocalDate getLeaveDate() { return leaveDate; }
    public void setLeaveDate(LocalDate leaveDate) { this.leaveDate = leaveDate; }
    public String getPeriodSlot() { return periodSlot; }
    public void setPeriodSlot(String periodSlot) { this.periodSlot = periodSlot; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getOffCampus() { return offCampus; }
    public void setOffCampus(String offCampus) { this.offCampus = offCampus; }
    public LocalDateTime getDepartureTime() { return departureTime; }
    public void setDepartureTime(LocalDateTime departureTime) { this.departureTime = departureTime; }
    public LocalDateTime getPlannedReturnTime() { return plannedReturnTime; }
    public void setPlannedReturnTime(LocalDateTime plannedReturnTime) { this.plannedReturnTime = plannedReturnTime; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public Integer getPeriodCount() { return periodCount; }
    public void setPeriodCount(Integer periodCount) { this.periodCount = periodCount; }
    public String getLeaveCourses() { return leaveCourses; }
    public void setLeaveCourses(String leaveCourses) { this.leaveCourses = leaveCourses; }
}
