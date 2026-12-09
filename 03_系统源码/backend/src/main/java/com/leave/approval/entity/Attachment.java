package com.leave.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 附件元数据（目标模型 attachment）。
 * 文件本体存放在受保护目录，不进数据库；下载必须经过后端鉴权，不暴露可猜测的静态路径。
 */
@TableName("attachment")
public class Attachment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long revisionId;
    private String originalFileName;
    private String storageKey;
    private Long sizeBytes;
    private String detectedMime;
    private byte[] sha256;
    private Integer isMedical;
    private String uploadStatus;
    private Long uploaderId;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRevisionId() { return revisionId; }
    public void setRevisionId(Long revisionId) { this.revisionId = revisionId; }
    public String getOriginalFileName() { return originalFileName; }
    public void setOriginalFileName(String originalFileName) { this.originalFileName = originalFileName; }
    public String getStorageKey() { return storageKey; }
    public void setStorageKey(String storageKey) { this.storageKey = storageKey; }
    public Long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }
    public String getDetectedMime() { return detectedMime; }
    public void setDetectedMime(String detectedMime) { this.detectedMime = detectedMime; }
    public byte[] getSha256() { return sha256; }
    public void setSha256(byte[] sha256) { this.sha256 = sha256; }
    public Integer getIsMedical() { return isMedical; }
    public void setIsMedical(Integer isMedical) { this.isMedical = isMedical; }
    public String getUploadStatus() { return uploadStatus; }
    public void setUploadStatus(String uploadStatus) { this.uploadStatus = uploadStatus; }
    public Long getUploaderId() { return uploaderId; }
    public void setUploaderId(Long uploaderId) { this.uploaderId = uploaderId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
