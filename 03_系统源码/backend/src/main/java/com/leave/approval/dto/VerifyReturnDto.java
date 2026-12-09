package com.leave.approval.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

/** 辅导员核验请求体。 */
public class VerifyReturnDto {

    /** RETURNED / NOT_RETURNED / UNABLE_TO_VERIFY / DATE_DISCREPANCY */
    @NotBlank(message = "核验结果不能为空")
    private String result;

    /** 核实的实际返校时间；RETURNED 时必填。 */
    private LocalDateTime verifiedReturnTime;

    private String note;

    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public LocalDateTime getVerifiedReturnTime() { return verifiedReturnTime; }
    public void setVerifiedReturnTime(LocalDateTime verifiedReturnTime) { this.verifiedReturnTime = verifiedReturnTime; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
