package com.leave.approval.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 通用审计写入。
 *
 * <p>存在的意义是让"拒绝也要留痕"有一个统一入口：查询类服务（统计、查寝、考勤、任课教师、
 * 班级名册）在越权时调用 {@link #denied}，避免各服务各写一遍 AuditLog 组装逻辑。
 *
 * <p>detail 只写操作类型与范围，不写请假原因、文件名等敏感内容。
 */
@Service
public class AuditService {

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AuditService(AuditLogMapper auditLogMapper, ObjectMapper objectMapper, Clock clock) {
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** 记录一次被拒绝的访问（越权）。 */
    public void denied(SysUser operator, String actionCode, String targetType, Long targetId,
                       String reason, Map<String, Object> scope) {
        record(operator, actionCode, targetType, targetId, "DENIED", reason, scope);
    }

    /** 记录一次成功的查询/导出。 */
    public void success(SysUser operator, String actionCode, String targetType, Long targetId,
                        String note, Map<String, Object> scope) {
        record(operator, actionCode, targetType, targetId, "SUCCESS", note, scope);
    }

    private void record(SysUser operator, String actionCode, String targetType, Long targetId,
                        String result, String note, Map<String, Object> scope) {
        AuditLog log = new AuditLog();
        log.setOperatorId(operator == null ? null : operator.getId());
        log.setOperatorRoleCode(operator == null ? null : operator.getRoleCode());
        log.setActionCode(actionCode);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setResult(result);
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("note", note);
            if (scope != null) {
                detail.putAll(scope);
            }
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }
}
