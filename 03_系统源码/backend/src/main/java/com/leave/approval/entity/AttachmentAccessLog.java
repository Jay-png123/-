package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 附件访问审计（目标模型 attachment_access_log）：每次下载/查看都留痕，允许与拒绝都记。 */
@TableName("attachment_access_log")
public class AttachmentAccessLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long attachmentId;
    private Long operatorId;
    private String operatorRoleCode;
    private String accessAction;
    private String result;
    private LocalDateTime accessedAt;
    private String requestTraceId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAttachmentId() { return attachmentId; }
    public void setAttachmentId(Long attachmentId) { this.attachmentId = attachmentId; }
    public Long getOperatorId() { return operatorId; }
    public void setOperatorId(Long operatorId) { this.operatorId = operatorId; }
    public String getOperatorRoleCode() { return operatorRoleCode; }
    public void setOperatorRoleCode(String operatorRoleCode) { this.operatorRoleCode = operatorRoleCode; }
    public String getAccessAction() { return accessAction; }
    public void setAccessAction(String accessAction) { this.accessAction = accessAction; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public LocalDateTime getAccessedAt() { return accessedAt; }
    public void setAccessedAt(LocalDateTime accessedAt) { this.accessedAt = accessedAt; }
    public String getRequestTraceId() { return requestTraceId; }
    public void setRequestTraceId(String requestTraceId) { this.requestTraceId = requestTraceId; }
}
