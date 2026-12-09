package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.dto.ApprovalDto;
import com.leave.approval.dto.CheckInDto;
import com.leave.approval.dto.LeaveRequestDto;
import com.leave.approval.dto.VerifyReturnDto;
import com.leave.approval.entity.ApprovalRule;
import com.leave.approval.entity.Course;
import com.leave.approval.entity.ApprovalStep;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.LeaveType;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.ReturnRecord;
import com.leave.approval.entity.ReturnRecordEvent;
import com.leave.approval.entity.SysRole;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.ApprovalRuleMapper;
import com.leave.approval.mapper.CourseMapper;
import com.leave.approval.mapper.ApprovalStepMapper;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.LeaveTypeMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.ReturnRecordEventMapper;
import com.leave.approval.mapper.ReturnRecordMapper;
import com.leave.approval.mapper.SysRoleMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.ReasonCipherService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 请假主流程服务（目标模型实现）。
 *
 * <p>数据结构遵循 DDL v1.3：申请主表只存流程状态，业务内容（起止时间、自然日、节数、
 * 组织与假别快照、加密原因）存于 leave_request_revision；审批节点按轮次 + 节点序号定位；
 * 授权从 sys_user_role / user_*_scope 解析。
 *
 * <p>审批路由：按请假自然日匹配 approval_rule 的区间（min/max + 是否含边界），
 * 命中 APPROVAL 生成审批节点，命中 SUSPENSION_REFERRAL 则转休学办理（REFERRED）。
 */
@Service
public class LeaveService {

    /** 审批类路由。 */
    private static final String ROUTE_APPROVAL = "APPROVAL";
    /** 超时长转休学办理。 */
    private static final String ROUTE_SUSPENSION = "SUSPENSION_REFERRAL";
    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalRuleMapper ruleMapper;
    private final CourseMapper courseMapper;
    private final com.leave.approval.mapper.StudentCourseMapper studentCourseMapper;
    private final com.leave.approval.mapper.AcademicSectionMapper sectionMapper;
    private final com.leave.approval.config.TermCalendar termCalendar;
    private final LeaveTypeMapper typeMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final ReturnRecordMapper recordMapper;
    private final ReturnRecordEventMapper eventMapper;
    private final OrgClassMapper orgClassMapper;
    private final OrgCollegeMapper orgCollegeMapper;
    private final AuditLogMapper auditLogMapper;
    private final DataScopeService scopeService;
    private final ObjectProvider<ReasonCipherService> cipherProvider;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public LeaveService(LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                        ApprovalStepMapper stepMapper, ApprovalRuleMapper ruleMapper, CourseMapper courseMapper,
                           com.leave.approval.mapper.StudentCourseMapper studentCourseMapper,
                           com.leave.approval.mapper.AcademicSectionMapper sectionMapper,
                           com.leave.approval.config.TermCalendar termCalendar,
                        LeaveTypeMapper typeMapper, SysUserMapper userMapper, SysRoleMapper roleMapper,
                        ReturnRecordMapper recordMapper, ReturnRecordEventMapper eventMapper,
                        OrgClassMapper orgClassMapper, OrgCollegeMapper orgCollegeMapper,
                        AuditLogMapper auditLogMapper, DataScopeService scopeService,
                        ObjectProvider<ReasonCipherService> cipherProvider,
                        ObjectMapper objectMapper, Clock clock) {
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.stepMapper = stepMapper;
        this.ruleMapper = ruleMapper;
        this.courseMapper = courseMapper;
        this.studentCourseMapper = studentCourseMapper;
        this.sectionMapper = sectionMapper;
        this.termCalendar = termCalendar;
        this.typeMapper = typeMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.recordMapper = recordMapper;
        this.eventMapper = eventMapper;
        this.orgClassMapper = orgClassMapper;
        this.orgCollegeMapper = orgCollegeMapper;
        this.auditLogMapper = auditLogMapper;
        this.scopeService = scopeService;
        this.cipherProvider = cipherProvider;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // ===================== 学生提交 =====================

    /** 学生提交请假申请或续假。 */
    @Transactional
    public Long submit(LoginUser login, LeaveRequestDto dto) {
        SysUser me = requireCurrentUser(login);
        if (!"STUDENT".equals(me.getRoleCode())) {
            throw new BusinessException(403, "仅学生可提交请假申请");
        }
        if (dto.getEndTime().isBefore(dto.getStartTime())) {
            throw new BusinessException("结束时间不能早于开始时间");
        }
        int days = naturalDays(dto.getStartTime(), dto.getEndTime());

        LeaveType type = typeMapper.selectById(dto.getLeaveTypeId());
        if (type == null || !Integer.valueOf(1).equals(type.getEnabled())) {
            throw new BusinessException("假别不存在或已停用");
        }

        Long parentId = dto.getParentId();
        if (parentId != null) {
            LeaveRequest parent = requestMapper.selectById(parentId);
            if (parent == null) {
                throw new BusinessException("续假关联的原申请不存在");
            }
            // 归属校验：只能对本人已批准的申请发起续假，防止把他人的申请挂成本人的父单
            if (!parent.getStudentId().equals(me.getId())) {
                throw new BusinessException(403, "只能对本人申请发起续假");
            }
            if (!List.of("APPROVED", "ON_LEAVE").contains(parent.getStatus())) {
                throw new BusinessException(409, "仅已批准的申请可发起续假");
            }
        }

        Long classId = me.getClassId();
        if (classId == null) {
            throw new BusinessException(400, "当前账号未配置班级范围，无法提交申请");
        }
        OrgClass org = orgClassMapper.selectById(classId);
        if (org == null) {
            throw new BusinessException(400, "当前账号的班级不存在");
        }
        OrgCollege college = orgCollegeMapper.selectById(org.getCollegeId());
        String collegeName = college == null ? "" : college.getName();

        RouteChain chain = routeChain(days, type.getId());
        List<String> chainCodes = chain.tiers().stream()
                .map(t -> roleCodeOf(t.getApproverRoleId()))
                .toList();
        String chainText = String.join(" → ", chainCodes);

        LeaveRequest req = new LeaveRequest();
        req.setRequestNo(generateNo());
        req.setStudentId(me.getId());
        req.setParentRequestId(parentId);
        req.setCurrentRevisionNo(1);
        req.setStatus("PENDING");
        req.setCurrentRoundNo(1);
        req.setCurrentStepNo(1);
        requestMapper.insert(req);

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setRequestId(req.getId());
        rev.setRevisionNo(1);
        rev.setStudentNameSnapshot(me.getRealName());
        rev.setStudentNoSnapshot(me.getStudentNo());
        rev.setCollegeIdSnapshot(org.getCollegeId());
        rev.setCollegeNameSnapshot(collegeName);
        rev.setClassIdSnapshot(org.getId());
        rev.setClassNameSnapshot(org.getName());
        rev.setLeaveTypeId(type.getId());
        rev.setLeaveTypeCodeSnapshot(type.getCode());
        rev.setLeaveTypeNameSnapshot(type.getName());
        rev.setStartTime(dto.getStartTime());
        rev.setEndTime(dto.getEndTime());
        rev.setDurationDays(days);
        rev.setDurationPolicyVersion("NATURAL_DAY_INCLUSIVE_V1");
        PeriodSummary summary = summarizePeriods(me.getId(), dto.getStartTime(), dto.getEndTime());
        rev.setPeriodCount(summary.periods());
        rev.setLeaveCourses(summary.courseNames());
        rev.setScheduleMissing(summary.scheduleMissing() ? 1 : 0);
        ReasonCipherService.Ciphertext encrypted = requireCipher()
                .encrypt(dto.getReason().getBytes(StandardCharsets.UTF_8), req.getId(), 1);
        rev.setReasonCiphertext(encrypted.data());
        rev.setReasonNonce(encrypted.nonce());
        rev.setReasonKeyVersion(ReasonCipherService.KEY_VERSION);
        rev.setSubmittedBy(me.getId());
        rev.setSubmittedAt(now());
        revisionMapper.insert(rev);

        // 逐级审批：按时长把所有应经过的层级一次性生成节点，step_no 从 1 递增。
        // 前面的节点未处理时，后续节点不会出现在任何人的待办里（按 current_step_no 定位）。
        int stepNo = 1;
        for (ApprovalRule tier : chain.tiers()) {
            ApprovalStep step = new ApprovalStep();
            step.setRequestId(req.getId());
            step.setRevisionId(rev.getId());
            step.setRoundNo(1);
            step.setStepNo(stepNo++);
            step.setRuleId(tier.getId());
            step.setRuleSetVersion(tier.getRuleSetVersion());
            step.setApproverRoleId(tier.getApproverRoleId());
            step.setApproverRoleCodeSnapshot(roleCodeOf(tier.getApproverRoleId()));
            step.setVisibleReason(tier.getVisibleReason());
            step.setVisibleAttachment(tier.getVisibleAttachment());
            step.setAssignedAt(now());
            stepMapper.insert(step);
        }

        audit(me, "LEAVE_SUBMIT", req.getId(), "SUCCESS",
                "时长 " + days + " 自然日，审批链：" + chainText
                        + (chain.referral() ? "，末级通过后转休学" : ""));
        return req.getId();
    }

    // ===================== 查询 =====================

    /** 学生查看本人申请列表。 */
    public List<Map<String, Object>> myRequests(LoginUser login) {
        SysUser me = requireCurrentUser(login);
        List<LeaveRequest> list = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getStudentId, me.getId())
                .orderByDesc(LeaveRequest::getCreatedAt)
                .orderByDesc(LeaveRequest::getId));
        List<Map<String, Object>> views = toViews(list, me);
        attachCheckInStatus(views);
        return views;
    }

    /**
     * 本人列表补充销假进度。
     *
     * <p>学生确认返校后申请状态仍是 APPROVED/ON_LEAVE，要到辅导员核验通过才变 COMPLETED。
     * 前端只看申请状态会把“已确认、等核验”的单子一直当成“待销假”提醒，
     * 所以这里把 return_record 的状态一并带出，供首页判断该不该催学生操作。
     * 一次 IN 查询覆盖整页，避免逐条查库。
     */
    private void attachCheckInStatus(List<Map<String, Object>> views) {
        if (views.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>(views.size());
        for (Map<String, Object> view : views) {
            Object id = view.get("id");
            if (id instanceof Number number) {
                ids.add(number.longValue());
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        List<ReturnRecord> records = recordMapper.selectList(new LambdaQueryWrapper<ReturnRecord>()
                .in(ReturnRecord::getRequestId, ids));
        Map<Long, ReturnRecord> byRequest = new HashMap<>();
        for (ReturnRecord record : records) {
            byRequest.put(record.getRequestId(), record);
        }
        for (Map<String, Object> view : views) {
            Object id = view.get("id");
            ReturnRecord record = id instanceof Number number ? byRequest.get(number.longValue()) : null;
            view.put("checkInStatus", record == null ? null : record.getStatus());
            view.put("studentConfirmedAt", record == null ? null : record.getStudentConfirmedAt());
            view.put("actualReturnTime", record == null ? null : record.getActualReturnTime());
        }
    }

    /** 审批人待办：当前节点未处理、角色与数据范围匹配、申请处于审批中。 */
    public List<Map<String, Object>> pendingForTeacher(LoginUser login) {
        SysUser me = requireCurrentUser(login);
        List<ApprovalStep> openSteps = stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .isNull(ApprovalStep::getAction));
        if (openSteps.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ApprovalStep>> byRequest = new HashMap<>();
        for (ApprovalStep s : openSteps) {
            byRequest.computeIfAbsent(s.getRequestId(), k -> new ArrayList<>()).add(s);
        }
        List<LeaveRequest> pending = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getId, byRequest.keySet())
                .eq(LeaveRequest::getStatus, "PENDING"));
        List<LeaveRequest> mine = new ArrayList<>();
        for (LeaveRequest req : pending) {
            ApprovalStep step = currentStepOf(req);
            if (step == null) {
                continue;
            }
            LeaveRequestRevision rev = revisionOf(req);
            if (rev == null) {
                continue;
            }
            if (scopeService.canHandleStep(me.getId(), step.getApproverRoleCodeSnapshot(),
                    step.getAssignedUserId(), rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot())) {
                mine.add(req);
            }
        }
        return toViews(mine, me);
    }

    /** 申请详情：本人、当前审批人、该班级辅导员或管理员可见。 */
    public Map<String, Object> detail(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        assertCanView(me, req, rev);
        return viewOf(req, rev, me);
    }

    /** 审批步骤记录：与详情同一套授权判断；返回全部轮次，便于看到退回重提的历史。 */
    public List<ApprovalStep> steps(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        assertCanView(me, req, revisionOf(req));
        return stepsOf(requestId);
    }

    // ===================== 退回后重新提交 =====================

    /**
     * 退回补充后，学生修改内容并重新提交。
     *
     * <p>语义：生成新版本（revision_no + 1）与新审批轮次（round_no + 1），
     * 按新内容重新计算时长与审批链，从第 1 级重新审批；上一轮的审批节点保留为历史。
     */
    @Transactional
    public void resubmit(LoginUser login, Long requestId, LeaveRequestDto dto) {
        SysUser me = requireCurrentUser(login);
        if (!"STUDENT".equals(me.getRoleCode())) {
            throw new BusinessException(403, "仅学生可重新提交申请");
        }
        LeaveRequest req = mustGet(requestId);
        if (!req.getStudentId().equals(me.getId())) {
            throw new BusinessException(403, "只能重新提交本人申请");
        }
        if (!"RETURNED".equals(req.getStatus())) {
            throw new BusinessException(409, "仅被退回补充的申请可重新提交");
        }
        if (dto.getEndTime().isBefore(dto.getStartTime())) {
            throw new BusinessException("结束时间不能早于开始时间");
        }
        int days = naturalDays(dto.getStartTime(), dto.getEndTime());
        LeaveType type = typeMapper.selectById(dto.getLeaveTypeId());
        if (type == null || !Integer.valueOf(1).equals(type.getEnabled())) {
            throw new BusinessException("假别不存在或已停用");
        }
        Long classId = me.getClassId();
        if (classId == null) {
            throw new BusinessException(400, "当前账号未配置班级范围，无法提交申请");
        }
        OrgClass org = orgClassMapper.selectById(classId);
        if (org == null) {
            throw new BusinessException(400, "当前账号的班级不存在");
        }
        OrgCollege college = orgCollegeMapper.selectById(org.getCollegeId());
        RouteChain chain = routeChain(days, type.getId());

        int newRevisionNo = req.getCurrentRevisionNo() == null ? 1 : req.getCurrentRevisionNo() + 1;
        int newRoundNo = req.getCurrentRoundNo() == null ? 1 : req.getCurrentRoundNo() + 1;

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setRequestId(req.getId());
        rev.setRevisionNo(newRevisionNo);
        rev.setStudentNameSnapshot(me.getRealName());
        rev.setStudentNoSnapshot(me.getStudentNo());
        rev.setCollegeIdSnapshot(org.getCollegeId());
        rev.setCollegeNameSnapshot(college == null ? "" : college.getName());
        rev.setClassIdSnapshot(org.getId());
        rev.setClassNameSnapshot(org.getName());
        rev.setLeaveTypeId(type.getId());
        rev.setLeaveTypeCodeSnapshot(type.getCode());
        rev.setLeaveTypeNameSnapshot(type.getName());
        rev.setStartTime(dto.getStartTime());
        rev.setEndTime(dto.getEndTime());
        rev.setDurationDays(days);
        rev.setDurationPolicyVersion("NATURAL_DAY_INCLUSIVE_V1");
        PeriodSummary summary = summarizePeriods(me.getId(), dto.getStartTime(), dto.getEndTime());
        rev.setPeriodCount(summary.periods());
        rev.setLeaveCourses(summary.courseNames());
        rev.setScheduleMissing(summary.scheduleMissing() ? 1 : 0);
        ReasonCipherService.Ciphertext encrypted = requireCipher()
                .encrypt(dto.getReason().getBytes(StandardCharsets.UTF_8), req.getId(), newRevisionNo);
        rev.setReasonCiphertext(encrypted.data());
        rev.setReasonNonce(encrypted.nonce());
        rev.setReasonKeyVersion(ReasonCipherService.KEY_VERSION);
        rev.setSubmittedBy(me.getId());
        rev.setSubmittedAt(now());
        revisionMapper.insert(rev);

        int stepNo = 1;
        for (ApprovalRule tier : chain.tiers()) {
            ApprovalStep step = new ApprovalStep();
            step.setRequestId(req.getId());
            step.setRevisionId(rev.getId());
            step.setRoundNo(newRoundNo);
            step.setStepNo(stepNo++);
            step.setRuleId(tier.getId());
            step.setRuleSetVersion(tier.getRuleSetVersion());
            step.setApproverRoleId(tier.getApproverRoleId());
            step.setApproverRoleCodeSnapshot(roleCodeOf(tier.getApproverRoleId()));
            step.setVisibleReason(tier.getVisibleReason());
            step.setVisibleAttachment(tier.getVisibleAttachment());
            step.setAssignedAt(now());
            stepMapper.insert(step);
        }

        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .eq(LeaveRequest::getStatus, "RETURNED")
                .set(LeaveRequest::getStatus, "PENDING")
                .set(LeaveRequest::getCurrentRevisionNo, newRevisionNo)
                .set(LeaveRequest::getCurrentRoundNo, newRoundNo)
                .set(LeaveRequest::getCurrentStepNo, 1));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        audit(me, "LEAVE_RESUBMIT", req.getId(), "SUCCESS",
                "第 " + newRoundNo + " 轮提交，版本 v" + newRevisionNo + "，时长 " + days + " 自然日");
    }

    /** 审批人已办：本人处理过的节点，按处理时间倒序。 */
    public Map<String, Object> handled(LoginUser login, Integer pageParam, Integer sizeParam) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        long offset = (long) (page - 1) * size;

        LambdaQueryWrapper<ApprovalStep> base = new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getAssignedUserId, me.getId())
                .isNotNull(ApprovalStep::getAction);
        long total = stepMapper.selectCount(base);
        List<ApprovalStep> rows = stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getAssignedUserId, me.getId())
                .isNotNull(ApprovalStep::getAction)
                .orderByDesc(ApprovalStep::getActedAt)
                .orderByDesc(ApprovalStep::getId)
                .last("limit " + size + " offset " + offset));

        List<Map<String, Object>> items = new ArrayList<>();
        for (ApprovalStep step : rows) {
            LeaveRequest req = requestMapper.selectById(step.getRequestId());
            if (req == null) {
                continue;
            }
            LeaveRequestRevision rev = revisionOf(req);
            Map<String, Object> m = new HashMap<>();
            m.put("kind", "APPROVAL");
            m.put("id", req.getId());
            m.put("requestNo", req.getRequestNo());
            m.put("status", req.getStatus());
            m.put("action", step.getAction());
            m.put("comment", step.getComment());
            m.put("actedAt", step.getActedAt());
            m.put("stepNo", step.getStepNo());
            m.put("roundNo", step.getRoundNo());
            if (rev != null) {
                m.put("studentName", rev.getStudentNameSnapshot());
                m.put("studentNo", rev.getStudentNoSnapshot());
                m.put("className", rev.getClassNameSnapshot());
                m.put("typeName", rev.getLeaveTypeNameSnapshot());
                m.put("startTime", rev.getStartTime());
                m.put("endTime", rev.getEndTime());
                m.put("days", rev.getDurationDays());
            }
            items.add(m);
        }
        // 销假核验同样是“我处理过的事”，一并出现在已办里，避免核验完就查不到
        long checkInTotal = recordMapper.selectCount(new LambdaQueryWrapper<ReturnRecord>()
                .eq(ReturnRecord::getCounselorId, me.getId())
                .isNotNull(ReturnRecord::getCounselorVerifiedAt));
        List<ReturnRecord> checkIns = recordMapper.selectList(new LambdaQueryWrapper<ReturnRecord>()
                .eq(ReturnRecord::getCounselorId, me.getId())
                .isNotNull(ReturnRecord::getCounselorVerifiedAt)
                .orderByDesc(ReturnRecord::getCounselorVerifiedAt)
                .last("limit " + size + " offset " + offset));
        for (ReturnRecord record : checkIns) {
            LeaveRequest req = requestMapper.selectById(record.getRequestId());
            if (req == null) {
                continue;
            }
            LeaveRequestRevision rev = revisionOf(req);
            Map<String, Object> m = new HashMap<>();
            m.put("kind", "CHECKIN");
            m.put("id", req.getId());
            m.put("requestNo", req.getRequestNo());
            m.put("status", req.getStatus());
            m.put("action", record.getVerificationResult());
            m.put("comment", record.getCounselorNote());
            m.put("actedAt", record.getCounselorVerifiedAt());
            if (rev != null) {
                m.put("studentName", rev.getStudentNameSnapshot());
                m.put("studentNo", rev.getStudentNoSnapshot());
                m.put("className", rev.getClassNameSnapshot());
                m.put("typeName", rev.getLeaveTypeNameSnapshot());
                m.put("startTime", rev.getStartTime());
                m.put("endTime", rev.getEndTime());
                m.put("days", rev.getDurationDays());
            }
            items.add(m);
        }
        items.sort((a, b) -> {
            java.time.LocalDateTime ta = (java.time.LocalDateTime) a.get("actedAt");
            java.time.LocalDateTime tb = (java.time.LocalDateTime) b.get("actedAt");
            if (ta == null && tb == null) {
                return 0;
            }
            if (ta == null) {
                return 1;
            }
            if (tb == null) {
                return -1;
            }
            return tb.compareTo(ta);
        });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total + checkInTotal);
        return data;
    }

    /** 待销假：假期已结束但学生尚未确认返校，供辅导员催办。 */
    public Map<String, Object> checkInOverdue(LoginUser login, Integer pageParam, Integer sizeParam) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        long offset = (long) (page - 1) * size;

        Set<Long> classIds = scopeService.classIds(me.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        if (!scopeService.hasRole(me.getId(), "COUNSELOR") || classIds.isEmpty()) {
            data.put("items", List.of());
            data.put("page", page);
            data.put("pageSize", size);
            data.put("total", 0L);
            return data;
        }
        List<Long> ids = new ArrayList<>(classIds);
        data.put("items", recordMapper.selectCheckInOverdue(ids, offset, size));
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", recordMapper.countCheckInOverdue(ids));
        return data;
    }

    // ===================== 审批 =====================

    /** 审批处理：校验身份、角色、数据范围、当前节点，条件更新保证并发唯一结果。 */
    @Transactional
    public void approve(LoginUser login, Long requestId, ApprovalDto dto) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!"PENDING".equals(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可审批");
        }
        ApprovalStep step = currentStepOf(req);
        if (step == null) {
            throw new BusinessException(409, "当前无可处理节点");
        }
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            throw new BusinessException(409, "申请版本缺失，无法审批");
        }
        if (!scopeService.canHandleStep(me.getId(), step.getApproverRoleCodeSnapshot(),
                step.getAssignedUserId(), rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot())) {
            throw new BusinessException(403, "无权处理该申请");
        }
        String action = dto.getAction();
        if (!List.of("APPROVE", "REJECT", "RETURN").contains(action)) {
            throw new BusinessException("审批动作非法");
        }

        ApprovalStep stepUpdate = new ApprovalStep();
        stepUpdate.setId(step.getId());
        stepUpdate.setAssignedUserId(me.getId());
        stepUpdate.setAction(action);
        stepUpdate.setComment(dto.getComment());
        stepUpdate.setActedAt(now());
        int stepRows = stepMapper.update(stepUpdate, new LambdaUpdateWrapper<ApprovalStep>()
                .eq(ApprovalStep::getId, step.getId())
                .isNull(ApprovalStep::getAction));
        if (stepRows == 0) {
            throw new BusinessException(409, "节点已被处理，请勿重复操作");
        }

        String newStatus;
        Integer newStepNo = req.getCurrentStepNo();
        switch (action) {
            case "REJECT" -> newStatus = "REJECTED";
            case "RETURN" -> newStatus = "RETURNED";
            case "APPROVE" -> {
                ApprovalStep next = nextOpenStep(req);
                newStatus = nextStatusAfterApprove(rev.getDurationDays(), rev.getLeaveTypeId(), next != null);
                newStepNo = next == null ? null : next.getStepNo();
            }
            default -> throw new BusinessException("审批动作非法");
        }

        LambdaUpdateWrapper<LeaveRequest> reqWrapper = new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .eq(LeaveRequest::getStatus, "PENDING")
                .set(LeaveRequest::getStatus, newStatus)
                .set(LeaveRequest::getCurrentStepNo, newStepNo);
        int reqRows = requestMapper.update(null, reqWrapper);
        if (reqRows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        audit(me, "LEAVE_APPROVE_" + action, req.getId(), "SUCCESS",
                "节点 " + step.getStepNo() + " 处理为 " + action);

        // 续假通过后，把原申请的批准期限同步延长；否则查出勤时原单仍是旧期限
        if ("APPROVED".equals(newStatus) && req.getParentRequestId() != null) {
            extendParent(req.getParentRequestId(), rev, me);
        }
    }

    /**
     * 续假获批后延长原申请的当前版本期限。
     *
     * <p>只延长、不缩短：若续假结束时间不晚于原期限则不处理。原申请的状态保持不变，
     * 由定时任务在假期开始时统一置为 ON_LEAVE。
     */
    private void extendParent(Long parentId, LeaveRequestRevision childRev, SysUser operator) {
        LeaveRequest parent = requestMapper.selectById(parentId);
        if (parent == null) {
            return;
        }
        LeaveRequestRevision parentRev = revisionOf(parent);
        if (parentRev == null) {
            return;
        }
        if (!childRev.getEndTime().isAfter(parentRev.getEndTime())) {
            return;
        }
        int newDays = naturalDays(parentRev.getStartTime(), childRev.getEndTime());
        revisionMapper.update(null, new LambdaUpdateWrapper<LeaveRequestRevision>()
                .eq(LeaveRequestRevision::getId, parentRev.getId())
                .set(LeaveRequestRevision::getEndTime, childRev.getEndTime())
                .set(LeaveRequestRevision::getDurationDays, newDays));
        audit(operator, "LEAVE_RENEW_EXTEND", parentId, "SUCCESS",
                "续假通过，原申请期限延长至 " + childRev.getEndTime().toLocalDate()
                        + "（共 " + newDays + " 天）");
    }

    /** 定时任务调用：把已开始且尚未结束的已批准申请置为「休假中」。 */
    @Transactional
    public int promoteApprovedToOnLeave(int limit) {
        List<LeaveRequest> candidates = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getStatus, "APPROVED")
                .last("limit " + Math.max(1, limit)));
        int changed = 0;
        for (LeaveRequest r : candidates) {
            LeaveRequestRevision rev = revisionOf(r);
            if (rev == null) {
                continue;
            }
            if (!now().isBefore(rev.getStartTime()) && now().isBefore(rev.getEndTime())) {
                changed += requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                        .eq(LeaveRequest::getId, r.getId())
                        .eq(LeaveRequest::getStatus, "APPROVED")
                        .set(LeaveRequest::getStatus, "ON_LEAVE"));
            }
        }
        return changed;
    }

    // ===================== 撤销 / 归档 =====================

    /** 请假开始前撤销。 */
    @Transactional
    public void revoke(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!req.getStudentId().equals(me.getId())) {
            throw new BusinessException(403, "只能撤销本人申请");
        }
        if (!List.of("PENDING", "APPROVED").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可撤销");
        }
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null || !rev.getStartTime().isAfter(now())) {
            throw new BusinessException(409, "请假已开始，不能撤销");
        }
        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .in(LeaveRequest::getStatus, List.of("PENDING", "APPROVED"))
                .set(LeaveRequest::getStatus, "REVOKED"));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        audit(me, "LEAVE_REVOKE", req.getId(), "SUCCESS", "开始前撤销");
    }

    /** 归档已销假申请，仅管理员。 */
    @Transactional
    public void archive(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        if (!scopeService.hasRole(me.getId(), "ADMIN")) {
            throw new BusinessException(403, "仅管理员可归档");
        }
        LeaveRequest req = mustGet(requestId);
        if (!"COMPLETED".equals(req.getStatus())) {
            throw new BusinessException(409, "仅已销假申请可归档");
        }
        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .eq(LeaveRequest::getStatus, "COMPLETED")
                .set(LeaveRequest::getStatus, "ARCHIVED"));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        audit(me, "LEAVE_ARCHIVE", req.getId(), "SUCCESS", "销假完成后归档");
    }

    // ===================== 销假 =====================

    /** 阶段一：学生本人确认返校。 */
    @Transactional
    public Map<String, Object> confirmReturn(LoginUser login, Long requestId, CheckInDto dto) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!req.getStudentId().equals(me.getId())) {
            throw new BusinessException(403, "只能由本人确认返校");
        }
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可办理销假");
        }
        LocalDateTime reported = dto.getActualReturnTime();
        if (reported.isAfter(now())) {
            throw new BusinessException("返校时间不能晚于当前时间");
        }
        ReturnRecord existing = recordOf(req.getId());
        if (existing != null) {
            throw new BusinessException(409, "该申请已存在销假记录，请勿重复提交");
        }
        ReturnRecord record = new ReturnRecord();
        record.setRequestId(req.getId());
        record.setStatus("WAITING_COUNSELOR");
        record.setVerificationMode("STUDENT_AND_COUNSELOR");
        record.setStudentReportedReturnTime(reported);
        record.setStudentConfirmedBy(me.getId());
        record.setStudentConfirmedAt(now());
        record.setStudentNote(dto.getNote());
        record.setCreatedBy(me.getId());
        record.setVersion(0L);
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "该申请已存在销假记录，请勿重复提交");
        }
        appendEvent(record, "STUDENT_CONFIRMED", me, null, reported, dto.getNote());
        audit(me, "CHECKIN_STUDENT_CONFIRMED", req.getId(), "SUCCESS", "学生确认返校，等待辅导员核验");
        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", record.getStatus());
        return data;
    }

    /** 阶段二：所属班级辅导员核验。 */
    @Transactional
    public Map<String, Object> verifyReturn(LoginUser login, Long requestId, VerifyReturnDto dto) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可办理销假");
        }
        LeaveRequestRevision rev = revisionOf(req);
        Long classId = rev == null ? null : rev.getClassIdSnapshot();
        if (!scopeService.isCounselorOf(me.getId(), classId)) {
            throw new BusinessException(403, "仅该班级辅导员可核验");
        }
        ReturnRecord record = recordOf(req.getId());
        if (record == null) {
            throw new BusinessException(409, "尚无待核验的销假记录");
        }
        if (!List.of("WAITING_COUNSELOR", "FOLLOW_UP").contains(record.getStatus())) {
            throw new BusinessException(409, "该销假记录已处理");
        }
        if (record.getStudentConfirmedBy() == null || record.getStudentConfirmedAt() == null) {
            throw new BusinessException(409, "记录缺少学生确认信息，不可核验");
        }
        if (!record.getStudentConfirmedBy().equals(req.getStudentId())) {
            throw new BusinessException(409, "记录确认人与申请学生不一致，不可核验");
        }
        String result = dto.getResult();
        if (!List.of("RETURNED", "NOT_RETURNED", "UNABLE_TO_VERIFY", "DATE_DISCREPANCY").contains(result)) {
            throw new BusinessException("核验结果非法");
        }
        LocalDateTime verifiedTime = dto.getVerifiedReturnTime();
        if ("RETURNED".equals(result) && verifiedTime == null) {
            throw new BusinessException("确认已返校必须提供核实返校时间");
        }
        if (verifiedTime != null && verifiedTime.isAfter(now())) {
            throw new BusinessException("核实返校时间不能晚于当前时间");
        }

        boolean completed = "RETURNED".equals(result);
        ReturnRecord update = new ReturnRecord();
        update.setId(record.getId());
        update.setVerificationResult(result);
        update.setCounselorId(me.getId());
        update.setCounselorVerifiedAt(now());
        update.setCounselorNote(dto.getNote());
        update.setStatus(completed ? "COMPLETED" : "FOLLOW_UP");
        update.setVersion(record.getVersion() == null ? 1L : record.getVersion() + 1);
        if (completed) {
            update.setActualReturnTime(verifiedTime);
        }
        int rows = recordMapper.update(update, new LambdaUpdateWrapper<ReturnRecord>()
                .eq(ReturnRecord::getId, record.getId())
                .eq(ReturnRecord::getVersion, record.getVersion())
                .in(ReturnRecord::getStatus, List.of("WAITING_COUNSELOR", "FOLLOW_UP")));
        if (rows == 0) {
            throw new BusinessException(409, "销假记录已被处理，请勿重复操作");
        }
        if (completed) {
            int reqRows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                    .eq(LeaveRequest::getId, req.getId())
                    .in(LeaveRequest::getStatus, List.of("APPROVED", "ON_LEAVE"))
                    .set(LeaveRequest::getStatus, "COMPLETED"));
            if (reqRows == 0) {
                throw new BusinessException(409, "申请状态已变更，请刷新后重试");
            }
        }
        appendEvent(record, completed ? "COUNSELOR_VERIFIED" : "FOLLOW_UP_RECORDED", me, result,
                verifiedTime != null ? verifiedTime : record.getStudentReportedReturnTime(), dto.getNote());
        if (completed) {
            appendEvent(record, "RETURN_COMPLETED", me, result, verifiedTime, null);
        }
        audit(me, completed ? "CHECKIN_COUNSELOR_VERIFIED" : "CHECKIN_FOLLOW_UP", req.getId(), "SUCCESS",
                completed ? "辅导员确认已返校，销假完成" : "辅导员登记跟进结果，申请未结案");
        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", update.getStatus());
        if (completed) {
            data.put("requestStatus", "COMPLETED");
        }
        return data;
    }

    /** 销假进度：本人或该班级辅导员可读。 */
    public Map<String, Object> checkInProgress(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        boolean own = req.getStudentId().equals(me.getId());
        boolean counselor = !own && scopeService.isCounselorOf(me.getId(),
                rev == null ? null : rev.getClassIdSnapshot());
        if (!own && !counselor) {
            throw new BusinessException(403, "无权查看销假进度");
        }
        ReturnRecord record = recordOf(req.getId());
        Map<String, Object> m = new HashMap<>();
        m.put("requestId", req.getId());
        if (record == null) {
            m.put("status", null);
            return m;
        }
        m.put("returnRecordId", record.getId());
        m.put("status", record.getStatus());
        m.put("studentReportedReturnTime", record.getStudentReportedReturnTime());
        m.put("studentConfirmedAt", record.getStudentConfirmedAt());
        m.put("verificationResult", record.getVerificationResult());
        m.put("counselorId", record.getCounselorId());
        m.put("counselorVerifiedAt", record.getCounselorVerifiedAt());
        if (counselor) {
            m.put("events", eventsOf(record.getId()));
        }
        return m;
    }

    /** 辅导员销假待办：仅本人所带班级，有界分页。 */
    public Map<String, Object> checkInPending(LoginUser login, Integer pageParam, Integer pageSizeParam) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null ? 1 : pageParam;
        int pageSize = pageSizeParam == null ? 20 : pageSizeParam;
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(400, "分页参数非法");
        }
        long offset = (long) (page - 1) * pageSize;
        if (offset > 10_000_000L) {
            throw new BusinessException(400, "分页页码超出范围");
        }
        Set<Long> classIds = scopeService.classIds(me.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        if (!scopeService.hasRole(me.getId(), "COUNSELOR") || classIds.isEmpty()) {
            data.put("items", List.of());
            data.put("page", page);
            data.put("pageSize", pageSize);
            data.put("total", 0L);
            return data;
        }
        data.put("items", recordMapper.selectCheckInPending(new ArrayList<>(classIds), offset, pageSize));
        data.put("page", page);
        data.put("pageSize", pageSize);
        data.put("total", recordMapper.countCheckInPending(new ArrayList<>(classIds)));
        return data;
    }

    // ===================== 内部：路由与视图 =====================

    /** 自然日含首尾：同日为 1 天，周末与法定节假日不扣除。 */
    private int naturalDays(LocalDateTime start, LocalDateTime end) {
        return (int) (ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1);
    }

    /**
     * 按课表自动汇总请假区间内受影响的课程与节数。
     *
     * <p>口径：逐日判断，若当天是某门课的固定上课日，则该门课计入一次，
     * 节数按该课表时段的节次跨度累加。学生不再手工填写节数与课程。
     */
    /**
     * 按「学生个人课表 + 学校作息时间」计算请假区间内受影响的课程与节数。
     *
     * <p>口径：
     * <ul>
     *   <li>不同学生选课不同，因此以 student_course 为准，而不是按班级统一课表；</li>
     *   <li>逐日、逐节判断：某节课的时间段与请假时间段有重叠，才计入节数；</li>
     *   <li>按 start_week/end_week/parity 过滤周次与单双周，学期第一周由 TermCalendar 给出；</li>
     *   <li>同一天只对同一门课计一次课程名称，节数按实际重叠的节次累加。</li>
     * </ul>
     */
    private PeriodSummary summarizePeriods(Long studentId, LocalDateTime start, LocalDateTime end) {
        List<com.leave.approval.entity.StudentCourse> enrollments = studentCourseMapper.selectList(
                new LambdaQueryWrapper<com.leave.approval.entity.StudentCourse>()
                        .eq(com.leave.approval.entity.StudentCourse::getStudentId, studentId));
        if (enrollments.isEmpty()) {
            return new PeriodSummary(0, null, true);
        }
        List<Long> courseIds = enrollments.stream()
                .map(com.leave.approval.entity.StudentCourse::getCourseId).toList();
        List<Course> courses = courseMapper.selectBatchIds(courseIds).stream()
                .filter(c -> c.getEnabled() == null || c.getEnabled() == 1)
                .toList();
        if (courses.isEmpty()) {
            return new PeriodSummary(0, null, true);
        }
        Map<Integer, com.leave.approval.entity.AcademicSection> sections = new HashMap<>();
        for (com.leave.approval.entity.AcademicSection s : sectionMapper.selectList(null)) {
            sections.put(s.getPeriodNo(), s);
        }
        Map<Integer, List<Course>> byWeekday = new HashMap<>();
        for (Course c : courses) {
            byWeekday.computeIfAbsent(c.getWeekday(), k -> new ArrayList<>()).add(c);
        }

        int periods = 0;
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        java.time.LocalDate d = start.toLocalDate();
        java.time.LocalDate last = end.toLocalDate();
        while (!d.isAfter(last)) {
            List<Course> todays = byWeekday.get(d.getDayOfWeek().getValue());
            int week = termCalendar.weekOf(d);
            if (todays != null && week > 0) {
                for (Course c : todays) {
                    if (!matchesWeek(c, week)) {
                        continue;
                    }
                    boolean counted = false;
                    for (int p = c.getStartPeriod(); p <= c.getEndPeriod(); p++) {
                        com.leave.approval.entity.AcademicSection sec = sections.get(p);
                        if (sec == null) {
                            continue;
                        }
                        LocalDateTime secStart = d.atTime(sec.getStartTime());
                        LocalDateTime secEnd = d.atTime(sec.getEndTime());
                        // 时段有交集才算真正影响这节课
                        if (secStart.isBefore(end) && secEnd.isAfter(start)) {
                            periods++;
                            counted = true;
                        }
                    }
                    if (counted) {
                        names.add(c.getName());
                    }
                }
            }
            d = d.plusDays(1);
        }
        return new PeriodSummary(periods, names.isEmpty() ? null : String.join("、", names), false);
    }

    /** 判断某门课在第 week 周是否上课（周次范围 + 单双周）。 */
    private boolean matchesWeek(Course c, int week) {
        if (c.getStartWeek() != null && week < c.getStartWeek()) {
            return false;
        }
        if (c.getEndWeek() != null && week > c.getEndWeek()) {
            return false;
        }
        String parity = c.getParity();
        if ("ODD".equalsIgnoreCase(parity) && week % 2 == 0) {
            return false;
        }
        if ("EVEN".equalsIgnoreCase(parity) && week % 2 == 1) {
            return false;
        }
        return true;
    }

    /** 请假区间内受影响的节数与课程名称。 */
    private record PeriodSummary(int periods, String courseNames, boolean scheduleMissing) {
    }

    /** 命中当前时长区间的审批规则；区间按 min/max 与含边界标记判断。 */
    private RouteChain routeChain(int days, Long leaveTypeId) {
        List<ApprovalRule> rules = effectiveRules(leaveTypeId);
        // 逐级审批：把“起始时长已达到”的所有层级按由低到高排列，
        // 例如 10 天 = 辅导员 → 学院分管领导 → 院长 三级，而不是只选中某一级。
        List<ApprovalRule> tiers = rules.stream()
                .filter(r -> ROUTE_APPROVAL.equals(r.getRouteKind()))
                .filter(r -> lowerBoundReached(r, days))
                .sorted(Comparator.comparing(ApprovalRule::getMinDays)
                        .thenComparing(ApprovalRule::getRuleSetVersion))
                .toList();
        if (tiers.isEmpty()) {
            throw new BusinessException(400, "没有匹配当前请假时长的审批规则");
        }
        ApprovalRule referral = rules.stream()
                .filter(r -> ROUTE_SUSPENSION.equals(r.getRouteKind()))
                .filter(r -> inRange(r, days))
                .findFirst().orElse(null);
        return new RouteChain(tiers, referral != null,
                referral == null ? null : referral.getTargetProcessCode());
    }

    private List<ApprovalRule> effectiveRules(Long leaveTypeId) {
        LocalDateTime now = now();
        return ruleMapper.selectList(new LambdaQueryWrapper<ApprovalRule>()
                .eq(ApprovalRule::getEnabled, 1)
                .and(w -> w.isNull(ApprovalRule::getLeaveTypeId).or()
                        .eq(ApprovalRule::getLeaveTypeId, leaveTypeId))
                .le(ApprovalRule::getEffectiveFrom, now)
                .and(w -> w.isNull(ApprovalRule::getEffectiveTo)
                        .or().gt(ApprovalRule::getEffectiveTo, now)));
    }

    /** 该层级的起始时长是否已达到（按 min_inclusive 决定是否含等号）。 */
    private boolean lowerBoundReached(ApprovalRule rule, int days) {
        return Integer.valueOf(1).equals(rule.getMinInclusive())
                ? days >= rule.getMinDays()
                : days > rule.getMinDays();
    }

    /**
     * 某级审批通过后的申请状态：
     * 后面还有节点 → 继续审批中；已是末级 → 超过最长区间转休学（REFERRED），否则通过（APPROVED）。
     * 包级可见，便于单元测试直接验证末级判定。
     */
    String nextStatusAfterApprove(Integer durationDays, Long leaveTypeId, boolean hasNextStep) {
        if (hasNextStep) {
            return "PENDING";
        }
        boolean referral = durationDays != null && routeChain(durationDays, leaveTypeId).referral();
        return referral ? "REFERRED" : "APPROVED";
    }

    /** 审批链：按序经过的层级 + 末级通过后是否需要转休学办理。 */
    private record RouteChain(List<ApprovalRule> tiers, boolean referral, String referralTarget) {
    }

    private boolean inRange(ApprovalRule rule, int days) {
        boolean minOk = Integer.valueOf(1).equals(rule.getMinInclusive())
                ? days >= rule.getMinDays()
                : days > rule.getMinDays();
        if (!minOk) {
            return false;
        }
        if (rule.getMaxDays() == null) {
            return true;
        }
        return Integer.valueOf(1).equals(rule.getMaxInclusive())
                ? days <= rule.getMaxDays()
                : days < rule.getMaxDays();
    }

    private String roleCodeOf(Long roleId) {
        if (roleId == null) {
            return null;
        }
        SysRole role = roleMapper.selectById(roleId);
        return role == null ? null : role.getRoleCode();
    }

    private List<Map<String, Object>> toViews(List<LeaveRequest> list, SysUser me) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LeaveRequest req : list) {
            out.add(viewOf(req, revisionOf(req), me));
        }
        return out;
    }

    private Map<String, Object> viewOf(LeaveRequest req, LeaveRequestRevision rev, SysUser me) {
        boolean own = req.getStudentId().equals(me.getId());
        ApprovalStep current = currentStepOf(req);
        Long classId = rev == null ? null : rev.getClassIdSnapshot();
        // 原因可见性只由“本人 / 本班辅导员 / 当前节点且该节点允许看原因”三种身份决定，
        // 不借用其他层级节点的 visible_reason 标记。
        boolean counselorOfClass = !own && scopeService.isCounselorOf(me.getId(), classId);
        boolean handlerOfStep = !own && current != null && Integer.valueOf(1).equals(current.getVisibleReason())
                && scopeService.canHandleStep(me.getId(), current.getApproverRoleCodeSnapshot(),
                        current.getAssignedUserId(), classId,
                        rev == null ? null : rev.getCollegeIdSnapshot());
        boolean reasonVisible = own || counselorOfClass || handlerOfStep;
        Map<String, Object> m = new HashMap<>();
        m.put("id", req.getId());
        m.put("requestNo", req.getRequestNo());
        m.put("studentId", req.getStudentId());
        m.put("status", req.getStatus());
        m.put("currentStep", req.getCurrentStepNo());
        m.put("roundNo", req.getCurrentRoundNo());
        // 当前审批环节的角色，供页面直接显示“这条单现在在谁那里”，避免学生看不懂进度
        m.put("currentApproverRoleCode", current == null ? null : current.getApproverRoleCodeSnapshot());
        m.put("parentId", req.getParentRequestId());
        m.put("createdAt", req.getCreatedAt());
        if (rev != null) {
            m.put("studentName", rev.getStudentNameSnapshot());
        m.put("studentNo", rev.getStudentNoSnapshot());
            m.put("className", rev.getClassNameSnapshot());
            m.put("leaveTypeId", rev.getLeaveTypeId());
            m.put("typeName", rev.getLeaveTypeNameSnapshot());
            m.put("startTime", rev.getStartTime());
            m.put("endTime", rev.getEndTime());
            m.put("days", rev.getDurationDays());
            m.put("periodCount", rev.getPeriodCount());
            m.put("leaveCourses", rev.getLeaveCourses());
            m.put("reason", reasonVisible ? decryptReason(rev) : null);
        }
        m.put("rejectReason", lastRejectComment(req.getId()));
        return m;
    }

    private String decryptReason(LeaveRequestRevision rev) {
        ReasonCipherService cipher = cipherProvider.getIfAvailable();
        if (cipher == null || rev.getReasonCiphertext() == null) {
            return null;
        }
        try {
            byte[] plain = cipher.decrypt(
                    new ReasonCipherService.Ciphertext(rev.getReasonCiphertext(), rev.getReasonNonce()),
                    rev.getRequestId(), rev.getRevisionNo());
            return new String(plain, StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            // 单条密文无法解密（如演示密钥更换过）时只隐藏该条原因，
            // 不因一条历史数据让整个列表或详情接口失败。
            return null;
        }
    }

    private String lastRejectComment(Long requestId) {
        List<ApprovalStep> acted = stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, requestId)
                .in(ApprovalStep::getAction, List.of("REJECT", "RETURN"))
                .orderByDesc(ApprovalStep::getActedAt));
        return acted.isEmpty() ? null : acted.get(0).getComment();
    }

    private List<ApprovalStep> stepsOf(Long requestId) {
        return stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, requestId)
                .orderByAsc(ApprovalStep::getRoundNo)
                .orderByAsc(ApprovalStep::getStepNo));
    }

    private ApprovalStep currentStepOf(LeaveRequest req) {
        if (req.getCurrentStepNo() == null) {
            return null;
        }
        return stepMapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, req.getId())
                .eq(ApprovalStep::getRoundNo, req.getCurrentRoundNo())
                .eq(ApprovalStep::getStepNo, req.getCurrentStepNo())
                .isNull(ApprovalStep::getAction)
                .last("limit 1"));
    }

    private ApprovalStep nextOpenStep(LeaveRequest req) {
        return stepMapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, req.getId())
                .eq(ApprovalStep::getRoundNo, req.getCurrentRoundNo())
                .gt(ApprovalStep::getStepNo, req.getCurrentStepNo())
                .isNull(ApprovalStep::getAction)
                .orderByAsc(ApprovalStep::getStepNo)
                .last("limit 1"));
    }

    private LeaveRequestRevision revisionOf(LeaveRequest req) {
        if (req.getCurrentRevisionNo() == null) {
            return null;
        }
        return revisionMapper.selectOne(new LambdaQueryWrapper<LeaveRequestRevision>()
                .eq(LeaveRequestRevision::getRequestId, req.getId())
                .eq(LeaveRequestRevision::getRevisionNo, req.getCurrentRevisionNo())
                .last("limit 1"));
    }

    private ReturnRecord recordOf(Long requestId) {
        return recordMapper.selectOne(new LambdaQueryWrapper<ReturnRecord>()
                .eq(ReturnRecord::getRequestId, requestId));
    }

    private List<Map<String, Object>> eventsOf(Long returnRecordId) {
        List<ReturnRecordEvent> events = eventMapper.selectList(new LambdaQueryWrapper<ReturnRecordEvent>()
                .eq(ReturnRecordEvent::getReturnRecordId, returnRecordId)
                .orderByAsc(ReturnRecordEvent::getOccurredAt));
        List<Map<String, Object>> out = new ArrayList<>();
        for (ReturnRecordEvent e : events) {
            Map<String, Object> em = new HashMap<>();
            em.put("eventType", e.getEventType());
            em.put("result", e.getResult());
            em.put("reportedReturnTime", e.getReportedReturnTime());
            em.put("note", e.getNote());
            em.put("occurredAt", e.getOccurredAt());
            em.put("operatorRole", e.getOperatorRoleCode());
            out.add(em);
        }
        return out;
    }

    private void assertCanView(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return;
        }
        Long classId = rev == null ? null : rev.getClassIdSnapshot();
        Long collegeId = rev == null ? null : rev.getCollegeIdSnapshot();
        ApprovalStep current = currentStepOf(req);
        if (current != null && scopeService.canHandleStep(me.getId(),
                current.getApproverRoleCodeSnapshot(), current.getAssignedUserId(), classId, collegeId)) {
            return;
        }
        if (scopeService.isCounselorOf(me.getId(), classId)) {
            return;
        }
        if (scopeService.hasRole(me.getId(), "ADMIN")) {
            return;
        }
        throw new BusinessException(403, "无权查看该申请");
    }

    private SysUser requireCurrentUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }

    private LeaveRequest mustGet(Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) {
            throw new BusinessException("申请不存在");
        }
        return req;
    }

    private ReasonCipherService requireCipher() {
        ReasonCipherService cipher = cipherProvider.getIfAvailable();
        if (cipher == null) {
            throw new BusinessException(503, "原因加密未配置：请以 demo profile 启动并提供 DEMO_REASON_KEY_V1");
        }
        return cipher;
    }

    private String generateNo() {
        return "LV" + LocalDateTime.now(clock).format(NO_FORMAT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    private void appendEvent(ReturnRecord record, String eventType, SysUser me, String result,
                             LocalDateTime time, String note) {
        ReturnRecordEvent event = new ReturnRecordEvent();
        event.setReturnRecordId(record.getId());
        event.setEventType(eventType);
        event.setOperatorId(me == null ? null : me.getId());
        event.setOperatorRoleCode(me == null ? null : me.getRoleCode());
        event.setResult(result);
        event.setReportedReturnTime(time);
        event.setNote(note);
        event.setOccurredAt(now());
        eventMapper.insert(event);
    }

    /** 审计：detail 以 JSON 存储，键值固定，避免把自由文本拼进 JSON 造成非法内容。 */
    private void audit(SysUser me, String actionCode, Long targetId, String result, String note) {
        AuditLog log = new AuditLog();
        log.setOperatorId(me == null ? null : me.getId());
        log.setOperatorRoleCode(me == null ? null : me.getRoleCode());
        log.setActionCode(actionCode);
        log.setTargetType("LEAVE_REQUEST");
        log.setTargetId(targetId);
        log.setResult(result);
        if (note != null) {
            try {
                log.setDetailJson(objectMapper.writeValueAsString(Map.of("note", note)));
            } catch (Exception e) {
                log.setDetailJson(null);
            }
        }
        log.setOccurredAt(now());
        auditLogMapper.insert(log);
    }

    /** 供测试与后续切片复用：判断两个请求是否同一学生（续假归属校验）。 */
    static boolean sameStudent(LeaveRequest a, LeaveRequest b) {
        return a != null && b != null && Objects.equals(a.getStudentId(), b.getStudentId());
    }
}
