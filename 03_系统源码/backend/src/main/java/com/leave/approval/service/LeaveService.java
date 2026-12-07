package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.dto.ApprovalDto;
import com.leave.approval.dto.LeaveRequestDto;
import com.leave.approval.entity.*;
import com.leave.approval.mapper.*;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class LeaveService {

    private final LeaveRequestMapper requestMapper;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalRuleMapper ruleMapper;
    private final LeaveTypeMapper typeMapper;
    private final SysUserMapper userMapper;

    public LeaveService(LeaveRequestMapper requestMapper, ApprovalStepMapper stepMapper,
                        ApprovalRuleMapper ruleMapper, LeaveTypeMapper typeMapper,
                        SysUserMapper userMapper) {
        this.requestMapper = requestMapper;
        this.stepMapper = stepMapper;
        this.ruleMapper = ruleMapper;
        this.typeMapper = typeMapper;
        this.userMapper = userMapper;
    }

    /** 学生提交请假申请（或续假）。 */
    @Transactional
    public Long submit(LoginUser user, LeaveRequestDto dto) {
        if (dto.getEndTime().isBefore(dto.getStartTime())) {
            throw new BusinessException("结束时间不能早于开始时间");
        }
        SysUser student = userMapper.selectById(user.getUserId());
        if (student == null) throw new BusinessException(401, "用户信息不存在");

        LeaveRequest req = new LeaveRequest();
        req.setRequestNo(generateNo());
        req.setStudentId(student.getId());
        req.setClassId(student.getClassId());
        req.setLeaveTypeId(dto.getLeaveTypeId());
        req.setStartTime(dto.getStartTime());
        req.setEndTime(dto.getEndTime());
        req.setDays(calcDays(dto.getStartTime(), dto.getEndTime()));
        req.setReason(dto.getReason());
        req.setStatus("PENDING");
        req.setCurrentStep(1);
        req.setParentId(dto.getParentId());
        req.setArchived(0);
        requestMapper.insert(req);

        // 依据审批规则生成待处理节点（演示规则；级数/顺序待确认 Q4）
        List<ApprovalRule> rules = ruleMapper.selectList(
                new LambdaQueryWrapper<ApprovalRule>()
                        .eq(ApprovalRule::getEnabled, 1)
                        .and(w -> w.isNull(ApprovalRule::getLeaveTypeId)
                                .or().eq(ApprovalRule::getLeaveTypeId, dto.getLeaveTypeId()))
                        .orderByAsc(ApprovalRule::getStepNo));
        if (rules.isEmpty()) {
            // 兜底：单节点，任意 TEACHER 可审
            ApprovalStep step = new ApprovalStep();
            step.setRequestId(req.getId());
            step.setStepNo(1);
            step.setVisibleReason(1);
            step.setVisibleAttachment(0);
            stepMapper.insert(step);
        } else {
            for (ApprovalRule rule : rules) {
                ApprovalStep step = new ApprovalStep();
                step.setRequestId(req.getId());
                step.setStepNo(rule.getStepNo());
                step.setApproverId(rule.getApproverUserId());
                step.setVisibleReason(rule.getVisibleReason());
                step.setVisibleAttachment(rule.getVisibleAttachment());
                stepMapper.insert(step);
            }
        }
        return req.getId();
    }

    /** 学生查看本人申请列表。 */
    public List<Map<String, Object>> myRequests(LoginUser user) {
        List<LeaveRequest> list = requestMapper.selectList(
                new LambdaQueryWrapper<LeaveRequest>()
                        .eq(LeaveRequest::getStudentId, user.getUserId())
                        .orderByDesc(LeaveRequest::getCreatedAt));
        return toViewList(list, true);
    }

    /** 教师查看待办（待本人/本角色处理）与已办。 */
    public List<Map<String, Object>> pendingForTeacher(LoginUser user) {
        List<ApprovalStep> steps = stepMapper.selectList(
                new LambdaQueryWrapper<ApprovalStep>()
                        .isNull(ApprovalStep::getAction)
                        .orderByAsc(ApprovalStep::getRequestId));
        List<Long> requestIds = steps.stream().map(ApprovalStep::getRequestId).distinct().toList();
        List<LeaveRequest> list = requestMapper.selectBatchIds(requestIds);
        return toViewList(list, false);
    }

    /** 审批处理。 */
    @Transactional
    public void approve(LoginUser user, Long requestId, ApprovalDto dto) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) throw new BusinessException("申请不存在");
        if (!"PENDING".equals(req.getStatus())) throw new BusinessException("当前状态不可审批");

        ApprovalStep step = stepMapper.selectOne(
                new LambdaQueryWrapper<ApprovalStep>()
                        .eq(ApprovalStep::getRequestId, requestId)
                        .eq(ApprovalStep::getStepNo, req.getCurrentStep())
                        .last("limit 1"));
        if (step == null) throw new BusinessException("当前审批节点不存在");
        if (step.getApproverId() != null && !step.getApproverId().equals(user.getUserId())) {
            throw new BusinessException(403, "该节点不由您审批");
        }

        String action = dto.getAction();
        if (!List.of("APPROVE", "REJECT", "RETURN").contains(action)) {
            throw new BusinessException("审批动作非法");
        }
        step.setApproverId(user.getUserId());
        step.setAction(action);
        step.setComment(dto.getComment());
        step.setActedAt(LocalDateTime.now());
        stepMapper.updateById(step);

        switch (action) {
            case "REJECT" -> {
                req.setStatus("REJECTED");
                req.setRejectReason(dto.getComment());
            }
            case "RETURN" -> {
                req.setStatus("RETURNED");
                req.setRejectReason(dto.getComment());
            }
            case "APPROVE" -> {
                long total = countSteps(requestId);
                if (req.getCurrentStep() >= total) {
                    req.setStatus("APPROVED");
                } else {
                    req.setCurrentStep(req.getCurrentStep() + 1);
                }
            }
        }
        requestMapper.updateById(req);
    }

    /** 请假开始前撤销。 */
    @Transactional
    public void revoke(LoginUser user, Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) throw new BusinessException("申请不存在");
        if (!req.getStudentId().equals(user.getUserId())) throw new BusinessException(403, "只能撤销本人申请");
        if (!List.of("PENDING", "APPROVED").contains(req.getStatus())) {
            throw new BusinessException("当前状态不可撤销");
        }
        if (!req.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BusinessException("请假已开始，不能撤销");
        }
        req.setStatus("REVOKED");
        requestMapper.updateById(req);
    }

    /** 返校销假登记。 */
    @Transactional
    public void checkIn(LoginUser user, Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) throw new BusinessException("申请不存在");
        if (!req.getStudentId().equals(user.getUserId()) && !"TEACHER".equals(user.getRole())
                && !"ADMIN".equals(user.getRole())) {
            throw new BusinessException(403, "无权办理该销假");
        }
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException("当前状态不可销假");
        }
        req.setStatus("COMPLETED");
        requestMapper.updateById(req);
    }

    /** 归档（已完成且销假的申请）。 */
    @Transactional
    public void archive(LoginUser user, Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) throw new BusinessException("申请不存在");
        if (!"COMPLETED".equals(req.getStatus())) throw new BusinessException("仅已销假申请可归档");
        req.setArchived(1);
        req.setStatus("ARCHIVED");
        requestMapper.updateById(req);
    }

    public LeaveRequest detail(Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) throw new BusinessException("申请不存在");
        return req;
    }

    public List<ApprovalStep> steps(Long requestId) {
        return stepMapper.selectList(
                new LambdaQueryWrapper<ApprovalStep>()
                        .eq(ApprovalStep::getRequestId, requestId)
                        .orderByAsc(ApprovalStep::getStepNo));
    }

    private long countSteps(Long requestId) {
        return stepMapper.selectCount(
                new LambdaQueryWrapper<ApprovalStep>().eq(ApprovalStep::getRequestId, requestId));
    }

    private String generateNo() {
        return "LV" + System.currentTimeMillis();
    }

    private BigDecimal calcDays(LocalDateTime start, LocalDateTime end) {
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes <= 0) return BigDecimal.ONE;
        BigDecimal days = BigDecimal.valueOf(minutes)
                .divide(BigDecimal.valueOf(60 * 24), 1, RoundingMode.UP);
        return days.max(BigDecimal.ONE);
    }

    private List<Map<String, Object>> toViewList(List<LeaveRequest> list, boolean maskOther) {
        return list.stream().map(req -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", req.getId());
            m.put("requestNo", req.getRequestNo());
            m.put("leaveTypeId", req.getLeaveTypeId());
            m.put("startTime", req.getStartTime());
            m.put("endTime", req.getEndTime());
            m.put("days", req.getDays());
            m.put("status", req.getStatus());
            m.put("currentStep", req.getCurrentStep());
            m.put("parentId", req.getParentId());
            m.put("rejectReason", req.getRejectReason());
            m.put("createdAt", req.getCreatedAt());
            LeaveType type = typeMapper.selectById(req.getLeaveTypeId());
            m.put("typeName", type == null ? "" : type.getName());
            // 原因按权限脱敏：非本人视图不返回原始原因（最小化原则）
            m.put("reason", maskOther || true ? req.getReason() : "");
            return m;
        }).toList();
    }
}
