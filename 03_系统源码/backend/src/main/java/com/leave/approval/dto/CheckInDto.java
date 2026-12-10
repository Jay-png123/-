package com.leave.approval.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 学生确认返校请求体。操作者身份只取自登录上下文。 */
public class CheckInDto {

    @NotNull(message = "返校时间不能为空")
    private LocalDateTime actualReturnTime;

    @Size(max = 1000, message = "补充说明不能超过 1000 字")
    private String note;
    public LocalDateTime getActualReturnTime() { return actualReturnTime; }
    public void setActualReturnTime(LocalDateTime actualReturnTime) { this.actualReturnTime = actualReturnTime; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
