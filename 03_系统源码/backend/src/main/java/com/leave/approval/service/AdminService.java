package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端查询：待归档申请与审计日志。
 *
 * <p>仅管理员可访问；查询本身不写库，归档动作仍走 {@code LeaveService.archive}（含权限校验与审计）。
 */
@Service
public class AdminService {

    private static final int MAX_PAGE_SIZE = 100;

    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final AuditLogMapper auditLogMapper;
    private final SysUserMapper userMapper;
    private final DataScopeService scopeService;
    private final Clock clock;

    public AdminService(LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                        AuditLogMapper auditLogMapper, SysUserMapper userMapper,
                        DataScopeService scopeService, Clock clock) {
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.auditLogMapper = auditLogMapper;
        this.userMapper = userMapper;
        this.scopeService = scopeService;
        this.clock = clock;
    }

    private void requireAdmin(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        if (!scopeService.hasRole(me.getId(), "ADMIN")) {
            throw new BusinessException(403, "仅管理员可访问该功能");
        }
    }

    private int[] pageArgs(Integer pageParam, Integer sizeParam) {
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, MAX_PAGE_SIZE);
        return new int[]{page, size};
    }

    /**
     * 待归档：已销假（COMPLETED）、已驳回（REJECTED）或已转介（REFERRED）的申请，按更新时间倒序。
     * REFERRED 必须先有归档出口，否则超过 6 周的单会永久挂起。
     */
    public Map<String, Object> listArchivable(LoginUser login, Integer pageParam, Integer sizeParam) {
        return listByStatuses(login, pageParam, sizeParam, List.of("COMPLETED", "REJECTED", "REFERRED"));
    }

    /** 已归档：归档后仍可只读查询（需求 UC-09 要求授权人员仍能查到）。 */
    public Map<String, Object> listArchived(LoginUser login, Integer pageParam, Integer sizeParam) {
        return listByStatuses(login, pageParam, sizeParam, List.of("ARCHIVED"));
    }

    private Map<String, Object> listByStatuses(LoginUser login, Integer pageParam, Integer sizeParam,
                                               List<String> statuses) {
        requireAdmin(login);
        int[] ps = pageArgs(pageParam, sizeParam);
        int page = ps[0], size = ps[1];
        long offset = (long) (page - 1) * size;

        long total = requestMapper.selectCount(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStatus, statuses));
        List<LeaveRequest> rows = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStatus, statuses)
                .orderByDesc(LeaveRequest::getUpdatedAt)
                .orderByDesc(LeaveRequest::getId)
                .last("limit " + size + " offset " + offset));

        List<Map<String, Object>> items = new ArrayList<>();
        List<Long> requestIds = rows.stream().map(LeaveRequest::getId).toList();
        Map<Long, Integer> currentRevision = new java.util.HashMap<>();
        for (LeaveRequest req : rows) {
            currentRevision.put(req.getId(), req.getCurrentRevisionNo());
        }
        Map<Long, LeaveRequestRevision> revisions = new java.util.HashMap<>();
        if (!requestIds.isEmpty()) {
            for (LeaveRequestRevision rev : revisionMapper.selectList(
                    new LambdaQueryWrapper<LeaveRequestRevision>()
                            .in(LeaveRequestRevision::getRequestId, requestIds))) {
                Integer want = currentRevision.get(rev.getRequestId());
                if (want != null && want.equals(rev.getRevisionNo())) {
                    revisions.put(rev.getRequestId(), rev);
                }
            }
        }
        for (LeaveRequest req : rows) {
            LeaveRequestRevision rev = revisions.get(req.getId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", req.getId());
            m.put("requestNo", req.getRequestNo());
            m.put("status", req.getStatus());
            m.put("updatedAt", req.getUpdatedAt());
            if (rev != null) {
                m.put("studentName", rev.getStudentNameSnapshot());
                m.put("className", rev.getClassNameSnapshot());
                m.put("typeName", rev.getLeaveTypeNameSnapshot());
                m.put("startTime", rev.getStartTime());
                m.put("endTime", rev.getEndTime());
                m.put("leaveDate", rev.getLeaveDate());
                m.put("periodSlot", rev.getPeriodSlot());
                m.put("offCampus", rev.getOffCampus());
                m.put("departureTime", rev.getDepartureTime());
                m.put("plannedReturnTime", rev.getPlannedReturnTime());
                m.put("destination", rev.getDestination());
                m.put("days", rev.getDurationDays());
            }
            items.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        return data;
    }

    /** 审计日志：按时间倒序，可按动作前缀过滤。 */
    public Map<String, Object> listAuditLogs(LoginUser login, Integer pageParam, Integer sizeParam,
                                             String actionPrefix) {
        requireAdmin(login);
        int[] ps = pageArgs(pageParam, sizeParam);
        int page = ps[0], size = ps[1];
        long offset = (long) (page - 1) * size;

        LambdaQueryWrapper<AuditLog> countWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<AuditLog> listWrapper = new LambdaQueryWrapper<>();
        if (actionPrefix != null && !actionPrefix.isBlank()) {
            countWrapper.likeRight(AuditLog::getActionCode, actionPrefix.trim());
            listWrapper.likeRight(AuditLog::getActionCode, actionPrefix.trim());
        }
        long total = auditLogMapper.selectCount(countWrapper);
        List<AuditLog> rows = auditLogMapper.selectList(listWrapper
                .orderByDesc(AuditLog::getOccurredAt)
                .orderByDesc(AuditLog::getId)
                .last("limit " + size + " offset " + offset));

        List<Map<String, Object>> items = new ArrayList<>();
        // 一次性取操作人，避免逐条查库；同时兜底角色码为空的历史记录（导出/统计等系统写审计）
        List<Long> operatorIds = new ArrayList<>();
        for (AuditLog log : rows) {
            if (log.getOperatorId() != null && !operatorIds.contains(log.getOperatorId())) {
                operatorIds.add(log.getOperatorId());
            }
        }
        Map<Long, SysUser> operators = new LinkedHashMap<>();
        if (!operatorIds.isEmpty()) {
            for (SysUser user : userMapper.selectBatchIds(operatorIds)) {
                operators.put(user.getId(), user);
            }
        }
        for (AuditLog log : rows) {
            SysUser operator = log.getOperatorId() == null ? null : operators.get(log.getOperatorId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", log.getId());
            m.put("operatorId", log.getOperatorId());
            m.put("operatorName", operator == null ? null : operator.getRealName());
            m.put("operatorUsername", operator == null ? null : operator.getUsername());
            String roleCode = log.getOperatorRoleCode();
            if ((roleCode == null || roleCode.isBlank()) && operator != null) {
                roleCode = operator.getRoleCode();
            }
            m.put("operatorRoleCode", roleCode);
            m.put("actionCode", log.getActionCode());
            m.put("targetType", log.getTargetType());
            m.put("targetId", log.getTargetId());
            m.put("result", log.getResult());
            m.put("detailJson", log.getDetailJson());
            m.put("occurredAt", log.getOccurredAt());
            items.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        return data;
    }

    /** 审计日志可选的动作前缀，供前端下拉。 */
    public List<String> auditActionOptions(LoginUser login) {
        requireAdmin(login);
        return auditActionOptions0();
    }

    private List<String> auditActionOptions0() {
        return List.of("LEAVE_SUBMIT", "LEAVE_APPROVE", "LEAVE_REVOKE", "LEAVE_RESUBMIT",
                "LEAVE_ARCHIVE", "CHECKIN_", "ATTACHMENT_");
    }
}
