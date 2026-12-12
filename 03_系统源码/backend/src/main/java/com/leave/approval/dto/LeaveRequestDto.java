package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public class LeaveRequestDto {

    @NotNull(message = "假别不能为空")
    private Long leaveTypeId;

    /** 请假开始时间；时间可自由选择，页面提供常用时段快捷填充。 */
    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;

    /** 请假结束时间；与开始时间同日则按 1 天计。 */
    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;

    @NotBlank(message = "请假原因不能为空")
    @Size(max = 500, message = "请假原因不能超过 500 字")
    private String reason;

    /** 是否离校：YES / NO。 */
    @NotBlank(message = "请选择是否离校")
    private String offCampus;

    /** 离校时间：兼容保留字段；业务口径与请假开始时间一致，服务端按 startTime 兜底，前端无需填报。 */
    private LocalDateTime departureTime;

    /** 计划返校时间：兼容保留字段；业务口径与请假结束时间一致，服务端按 endTime 兜底，前端无需填报。 */
    private LocalDateTime plannedReturnTime;

    /** 外出地点/去向；仅 offCampus=YES 时必填。 */
    @Size(max = 200, message = "外出地点不能超过 200 字")
    private String destination;

    /** 续假时关联的原申请ID，首次申请为空。 */
    private Long parentId;

    /** 班次/时段：MORNING 上午 / AFTERNOON 下午 / EVENING 晚上；为空表示全天请假。单日单时段。 */
    @Size(max = 10, message = "班次取值非法")
    private String periodSlot;

    /** 课表节次数与课程名称由服务端按课表自动计算，该字段仅为兼容保留，传入值会被忽略。 */
    private Integer periodCount;

    /** 兼容保留字段，实际以服务端按课表汇总的结果为准。 */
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
    public String getPeriodSlot() { return periodSlot; }
    public void setPeriodSlot(String periodSlot) { this.periodSlot = periodSlot; }
    public Integer getPeriodCount() { return periodCount; }
    public void setPeriodCount(Integer periodCount) { this.periodCount = periodCount; }
    public String getLeaveCourses() { return leaveCourses; }
    public void setLeaveCourses(String leaveCourses) { this.leaveCourses = leaveCourses; }
}
