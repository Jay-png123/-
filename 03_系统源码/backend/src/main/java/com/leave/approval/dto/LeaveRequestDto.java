package com.leave.approval.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public class LeaveRequestDto {

    @NotNull(message = "假别不能为空")
    private Long leaveTypeId;

    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;

    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;

    @NotBlank(message = "请假原因不能为空")
    private String reason;

    /** 续假时关联的原申请ID，首次申请为空。 */
    private Long parentId;

    /** 申请人单独填报的课表节次数；非负整数，不由天数推算，不参与审批路由。 */
    @NotNull(message = "节数不能为空")
    @Min(value = 0, message = "节数必须为非负整数")
    private Integer periodCount;

    /** 请假课程（学校请假单的“请假课程”栏），可留空。 */
    @Size(max = 500, message = "请假课程不能超过 500 字")
    private String leaveCourses;

    public Long getLeaveTypeId() { return leaveTypeId; }
    public void setLeaveTypeId(Long leaveTypeId) { this.leaveTypeId = leaveTypeId; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public Integer getPeriodCount() { return periodCount; }
    public void setPeriodCount(Integer periodCount) { this.periodCount = periodCount; }
    public String getLeaveCourses() { return leaveCourses; }
    public void setLeaveCourses(String leaveCourses) { this.leaveCourses = leaveCourses; }
}
