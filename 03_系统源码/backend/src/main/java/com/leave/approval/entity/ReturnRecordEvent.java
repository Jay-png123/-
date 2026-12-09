package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 返校销假不可变业务事件（目标模型 return_record_event，对齐 DDL v1.3）。
 * 事件只按 return_record_id 归档，不再冗余 request_id。
 */
@TableName("return_record_event")
public class ReturnRecordEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long returnRecordId;
    private String eventType;
    private Long operatorId;
    private String operatorRoleCode;
    private String result;
    private LocalDateTime reportedReturnTime;
    private String note;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getReturnRecordId() { return returnRecordId; }
    public void setReturnRecordId(Long returnRecordId) { this.returnRecordId = returnRecordId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Long getOperatorId() { return operatorId; }
    public void setOperatorId(Long operatorId) { this.operatorId = operatorId; }
    public String getOperatorRoleCode() { return operatorRoleCode; }
    public void setOperatorRoleCode(String operatorRoleCode) { this.operatorRoleCode = operatorRoleCode; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public LocalDateTime getReportedReturnTime() { return reportedReturnTime; }
    public void setReportedReturnTime(LocalDateTime reportedReturnTime) { this.reportedReturnTime = reportedReturnTime; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public LocalDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(LocalDateTime occurredAt) { this.occurredAt = occurredAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
