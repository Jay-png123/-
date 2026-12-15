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
import com.leave.approval.mapper.HandledMapper;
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
import com.leave.approval.security.ReasonSimilarityService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
    /** 会收到审批待办的角色。 */
    private static final Set<String> APPROVER_ROLES =
            Set.of("COUNSELOR", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE");
    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String OFF_CAMPUS_YES = "YES";
    private static final String OFF_CAMPUS_NO = "NO";
    /** 班次/时段：上午/下午/晚上；为空表示全天请假。仅支持单日单时段。 */
    private static final Set<String> PERIOD_SLOTS = Set.of("MORNING", "AFTERNOON", "EVENING");
    /** 相似提示回看窗口（自然日）：只比对近半年的历史，太久远的原因没有提示价值。 */
    private static final int SIMILAR_LOOKBACK_DAYS = 180;
    /** 相似比对候选集上限：防止同班申请量异常时一次解密过多密文。 */
    private static final int SIMILAR_CANDIDATE_LIMIT = 50;
    /** 每组（本人/同班）最多返回的相似条数。 */
    private static final int SIMILAR_TOP_N = 5;

    /** 学生"本人 vs 同班"对比：同班有效样本不足该人数时不出均值（需求 §1.5(2)）。 */
    private static final int MIN_COMPARE_PEERS = 5;

    /**
     * 线上审批的最长请假区间：超过 42 天（6 周）的单据走完四级审批后必须转教务处线下办理。
     *
     * <p>这条约束写在服务层而不是只依赖 approval_rule 的 SUSPENSION_REFERRAL 配置，
     * 否则管理员误改/停用规则后，超长假单会被直接批成 APPROVED，线上流程与制度脱节。
     */
    private static final int MAX_ONLINE_LEAVE_DAYS = 42;

    /** 可归档的终态：已销假、已驳回、已转教务处线下办理。归档只改状态，不动业务数据。 */
    private static final List<String> ARCHIVABLE_STATUSES = List.of("COMPLETED", "REJECTED", "REFERRED");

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
    private final ReasonSimilarityService similarityService;
    private final AttachmentService attachmentService;
    private final NotificationService notificationService;
    private final HandledMapper handledMapper;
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
                        ReasonSimilarityService similarityService,
                        AttachmentService attachmentService,
                        NotificationService notificationService,
                        HandledMapper handledMapper,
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
        this.similarityService = similarityService;
        this.attachmentService = attachmentService;
        this.notificationService = notificationService;
        this.handledMapper = handledMapper;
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
        if (dto.getStartTime() == null || dto.getEndTime() == null) {
            throw new BusinessException("开始时间和结束时间不能为空");
        }
        if (dto.getEndTime().isBefore(dto.getStartTime())) {
            throw new BusinessException("结束时间不能早于开始时间");
        }
        double days = effectiveDays(dto.getStartTime(), dto.getEndTime(), dto.getPeriodSlot());
        if (days > 366) {
            throw new BusinessException(400, "请假时长超出系统限制（最多 366 个自然日）");
        }
        LocalDateTime start = dto.getStartTime();
        LocalDateTime end = dto.getEndTime();
        // 服务端兜底：开始日期不得早于今天（Asia/Shanghai），与前端日期选择器口径一致。
        if (start.toLocalDate().isBefore(LocalDate.now(clock))) {
            throw new BusinessException(400, "开始日期不能早于今天");
        }
        validateOffCampus(dto);
        validatePeriodSlot(dto);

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
            if ("REFERRED".equals(parent.getStatus())) {
                // 转教务处线下办理后，续假也必须线下走，系统内不再生成新单，避免线上/线下两条期限打架
                throw new BusinessException(409, "该申请已转教务处线下办理，续假请线下申请");
            }
            if (!List.of("APPROVED", "ON_LEAVE").contains(parent.getStatus())) {
                throw new BusinessException(409, "仅已批准的申请可发起续假");
            }
            LeaveRequestRevision parentRev = revisionOf(parent);
            if (parentRev == null) {
                throw new BusinessException(409, "原申请版本缺失，无法续假");
            }
            if (!now().isBefore(parentRev.getEndTime())) {
                throw new BusinessException(409, "原批准期限已届满，不能申请续假");
            }
            if (start.isBefore(parentRev.getEndTime())) {
                throw new BusinessException(400, "续假开始时间必须晚于原请假结束时间");
            }
            // 续假必须与原批准期限衔接：允许当天晚些时候开始，但不允许留出整天及以上的空档。
            // 否则 extendParent 会把这段空档一起算进“已批准”，等于静默扩大请假范围。
            LocalDateTime gapLimit = parentRev.getEndTime().toLocalDate().plusDays(1).atStartOfDay();
            if (start.isAfter(gapLimit)) {
                throw new BusinessException(400, "续假开始时间需与原批准期限衔接，不得留出空档");
            }
            // 同一父单允许多次续假，但新续假不得与已有续假时段重叠。
            List<LeaveRequest> siblings = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                    .eq(LeaveRequest::getParentRequestId, parentId)
                    .notIn(LeaveRequest::getStatus, List.of("REVOKED", "REJECTED", "ARCHIVED")));
            for (LeaveRequest sibling : siblings) {
                LeaveRequestRevision sr = revisionOf(sibling);
                if (sr == null) {
                    continue;
                }
                boolean overlap = start.isBefore(sr.getEndTime())
                        && end.isAfter(sr.getStartTime());
                if (overlap) {
                    throw new BusinessException(409, "续假时段与已有续假重叠");
                }
            }
        }

        // 本人已有申请时段不得重叠：否则同一学生可同时存在多条被批准的请假，重复计假。
        // 续假与父单是首尾相接（start >= 父单 end），不会被这里误判。
        assertNoOverlap(me, start, end);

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
        rev.setStartTime(start);
        rev.setEndTime(end);
        rev.setLeaveDate(start.toLocalDate());
        rev.setDurationDays(days);
        rev.setPeriodSlot(dto.getPeriodSlot());
        rev.setDurationPolicyVersion("NATURAL_DAY_INCLUSIVE_V1");
        applyOffCampus(rev, dto);
        PeriodSummary summary = summarizePeriods(me.getId(), start, end);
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
        notificationService.notify(me.getId(), "LEAVE_SUBMIT", "请假申请已提交",
                "单号 " + req.getRequestNo() + " 已进入审批流程", "LEAVE_REQUEST", req.getId(),
                "LEAVE_SUBMIT:" + req.getId());
        return req.getId();
    }

    // ===================== 查询 =====================

    /**
     * 学生本人申请的状态汇总：服务端基于全量数据统计，不受列表分页大小影响。
     *
     * <p>此前首页/个人中心的 KPI 由前端对"默认前 20 条"计数，申请超过 20 条后数字会失真。
     */
    public Map<String, Object> mySummary(LoginUser login) {
        SysUser me = requireCurrentUser(login);
        List<LeaveRequest> mine = requestMapper.selectList(
                new LambdaQueryWrapper<LeaveRequest>().eq(LeaveRequest::getStudentId, me.getId()));
        LocalDateTime now = now();
        int pending = 0, upcoming = 0, onLeave = 0, approved = 0, completed = 0;
        for (LeaveRequest req : mine) {
            String status = req.getStatus();
            if ("PENDING".equals(status)) {
                pending++;
            } else if ("COMPLETED".equals(status) || "ARCHIVED".equals(status)) {
                completed++;
            } else if ("APPROVED".equals(status) || "ON_LEAVE".equals(status)) {
                approved++;
                LeaveRequestRevision rev = revisionOf(req);
                if (rev == null) {
                    continue;
                }
                boolean started = rev.getStartTime() == null || !rev.getStartTime().isAfter(now);
                boolean ended = rev.getEndTime() != null && !rev.getEndTime().isAfter(now);
                if ("ON_LEAVE".equals(status) || started) {
                    if (!ended) {
                        onLeave++;
                    }
                } else if (!ended) {
                    upcoming++;
                }
            }
        }
        int verifying = 0;
        if (!mine.isEmpty()) {
            List<Long> ids = mine.stream().map(LeaveRequest::getId).toList();
            verifying = recordMapper.selectCount(new LambdaQueryWrapper<ReturnRecord>()
                    .in(ReturnRecord::getRequestId, ids)
                    .in(ReturnRecord::getStatus, List.of("WAITING_COUNSELOR", "FOLLOW_UP"))).intValue();
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pending", pending);
        data.put("upcoming", upcoming);
        data.put("onLeave", onLeave);
        data.put("verifying", verifying);
        data.put("approved", approved);
        data.put("completed", completed);
        data.put("total", mine.size());
        return data;
    }

    /**
     * 个人 vs 班级请假对比（本学期）：次数、总天数、总节数三项，与同班均值比相对位置。
     *
     * <p>需求 §1.5(2) 要求学生在个人中心看到"本人本学期情况 + 班级均值 + 相对位置"，
     * 隐私口径是<b>只聚合、不给明细</b>：
     * <ul>
     *   <li>均值只统计"除本人以外、本学期已批准过请假"的同学；</li>
     *   <li>同班有效样本少于 {@value #MIN_COMPARE_PEERS} 人时不出均值，返回"样本不足"；</li>
     *   <li>只返回本人三项、班级均值与"高于 / 接近 / 低于"的相对位置，
     *       不返回名次、占比、他人姓名或任何单据明细，无法反推"谁请了什么假"。</li>
     * </ul>
     */
    public Map<String, Object> myComparison(LoginUser login) {
        SysUser me = requireCurrentUser(login);
        // 对比是"我 vs 我的班级"，只有学生语义成立；辅导员有带班范围但自己不是被统计对象
        if (!"STUDENT".equals(me.getRoleCode()) || me.getClassId() == null) {
            throw new BusinessException(403, "仅学生可查看请假对比");
        }
        LocalDate termStart = termCalendar.getTermStart();
        List<Map<String, Object>> rows =
                requestMapper.selectClassTermAggregates(me.getClassId(), termStart);
        long myCnt = 0, myDays = 0, myPeriods = 0;
        long peerCnt = 0, peerDays = 0, peerPeriods = 0;
        int peerCount = 0;
        boolean found = false;
        for (Map<String, Object> row : rows) {
            if (me.getId().equals(((Number) row.get("studentId")).longValue())) {
                myCnt = ((Number) row.get("cnt")).longValue();
                myDays = ((Number) row.get("totalDays")).longValue();
                myPeriods = ((Number) row.get("totalPeriods")).longValue();
                found = true;
                continue;
            }
            peerCnt += ((Number) row.get("cnt")).longValue();
            peerDays += ((Number) row.get("totalDays")).longValue();
            peerPeriods += ((Number) row.get("totalPeriods")).longValue();
            peerCount++;
        }
        boolean comparable = peerCount >= MIN_COMPARE_PEERS;
        Map<String, Object> meMap = new LinkedHashMap<>();
        meMap.put("count", myCnt);
        meMap.put("days", myDays);
        meMap.put("periods", myPeriods);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("termStart", termStart.toString());
        data.put("me", meMap);
        data.put("peerCount", peerCount);
        data.put("minPeers", MIN_COMPARE_PEERS);
        data.put("comparable", comparable);
        data.put("hasRecord", found);
        if (!comparable) {
            // 样本不足时连均值都不出：3 个同学的平均值会被当成"班级普遍情况"
            data.put("avg", null);
            data.put("position", null);
            data.put("note", "同班有效样本不足 " + MIN_COMPARE_PEERS + " 人，暂不比较");
            return data;
        }
        Map<String, Object> avgMap = new LinkedHashMap<>();
        double avgCnt = (double) peerCnt / peerCount;
        double avgDays = (double) peerDays / peerCount;
        double avgPeriods = (double) peerPeriods / peerCount;
        avgMap.put("count", round1(avgCnt));
        avgMap.put("days", round1(avgDays));
        avgMap.put("periods", round1(avgPeriods));
        Map<String, Object> position = new LinkedHashMap<>();
        position.put("count", relativeOf(myCnt, avgCnt));
        position.put("days", relativeOf(myDays, avgDays));
        position.put("periods", relativeOf(myPeriods, avgPeriods));
        data.put("avg", avgMap);
        data.put("position", position);
        data.put("note", "同班均值只统计除你以外、本学期已批准请假的 " + peerCount + " 位同学");
        return data;
    }

    /**
     * 与班均比较的相对位置：高于 / 接近 / 低于。
     *
     * <p>容忍度取 1 个单位或均值的 20%（取大者）：差 0.3 天算接近，
     * 但"班均 1 次、本人 2 次"这种翻倍差异必须算高于，否则数值小时永远判定为"接近"。
     */
    private String relativeOf(double me, double avg) {
        double tolerance = Math.max(1.0, avg * 0.2);
        if (me - avg >= tolerance) {
            return "above";
        }
        if (avg - me >= tolerance) {
            return "below";
        }
        return "near";
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** 学生查看本人申请列表（有界分页，默认 20 条）。 */
    public Map<String, Object> myRequests(LoginUser login, Integer pageParam, Integer sizeParam) {
        return myRequests(login, pageParam, sizeParam, null, null);
    }

    /**
     * 我的申请（有界分页）。状态过滤走主表；假别通过当前版本 revision 快照关联，均在 SQL 层下推，
     * 筛选作用于全量而非当前页。
     */
    public Map<String, Object> myRequests(LoginUser login, Integer pageParam, Integer sizeParam,
                                          String status, String typeName) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        LambdaQueryWrapper<LeaveRequest> qw = new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getStudentId, me.getId());
        if (status != null && !status.isBlank()) {
            // “已批准”在个人中心汇总里同时包含 APPROVED 与 ON_LEAVE（未开始 + 休假中），
            // 列表筛选必须用同一口径，否则会出现“汇总 1 条、点进去 0 条”。
            // 支持逗号分隔多状态，便于前端一次性传入 APPROVED,ON_LEAVE。
            List<String> statuses = new ArrayList<>();
            for (String part : status.split(",")) {
                String code = part.trim();
                if (code.isEmpty() || statuses.contains(code)) {
                    continue;
                }
                statuses.add(code);
                if ("APPROVED".equals(code)) {
                    statuses.add("ON_LEAVE");
                }
            }
            if (statuses.size() == 1) {
                qw.eq(LeaveRequest::getStatus, statuses.get(0));
            } else if (!statuses.isEmpty()) {
                qw.in(LeaveRequest::getStatus, statuses);
            }
        }
        if (typeName != null && !typeName.isBlank()) {
            qw.apply("EXISTS (SELECT 1 FROM leave_request_revision v " +
                    "WHERE v.request_id = leave_request.id " +
                    "AND v.revision_no = leave_request.current_revision_no " +
                    "AND v.leave_type_name_snapshot = {0})", typeName);
        }
        long total = requestMapper.selectCount(qw);
        List<LeaveRequest> list = requestMapper.selectList(qw
                .orderByDesc(LeaveRequest::getCreatedAt)
                .orderByDesc(LeaveRequest::getId)
                .last("limit " + size + " offset " + ((long) (page - 1) * size)));
        List<Map<String, Object>> views = toViews(list, me);
        attachCheckInStatus(views);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", views);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        return data;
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
    public Map<String, Object> pendingForTeacher(LoginUser login, Integer pageParam, Integer sizeParam) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        // 非审批角色（学生/任课教师/查寝/管理员等）直接返回，不触发全表扫描。
        Set<String> myRoles = scopeService.roleCodes(me.getId());
        if (myRoles.stream().noneMatch(APPROVER_ROLES::contains)) {
            return pendingPage(List.of(), page, size);
        }
        List<ApprovalStep> openSteps = stepMapper.selectCurrentOpen();
        if (openSteps.isEmpty()) {
            return pendingPage(List.of(), page, size);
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
        return pendingPage(toViews(mine, me), page, size);
    }

    private Map<String, Object> pendingPage(List<Map<String, Object>> items, int page, int size) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", items.size());
        return data;
    }

    /** 申请详情：本人、当前审批人、该班级辅导员或管理员可见。 */
    public Map<String, Object> detail(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        assertCanView(me, req, rev);
        Map<String, Object> view = viewOf(req, rev, me);
        if (req.getStudentId().equals(me.getId())) {
            ReturnRecord record = recordOf(req.getId());
            view.put("checkInStatus", record == null ? null : record.getStatus());
        }
        ApprovalStep step = "PENDING".equals(req.getStatus()) ? currentStepOf(req) : null;
        view.put("canApprove", step != null && rev != null && scopeService.canHandleStep(me.getId(),
                step.getApproverRoleCodeSnapshot(), step.getAssignedUserId(),
                rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot()));
        return view;
    }

    /** 审批步骤记录：与详情同一套授权判断；返回全部轮次，便于看到退回重提的历史。 */
    public List<ApprovalStep> steps(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        assertCanView(me, req, revisionOf(req));
        return stepsOf(requestId);
    }

    // ===================== 审批相似申请提示 =====================

    /**
     * 审批端的请假原因查重提示：与该生本人近半年历史、同班同学近半年历史比对。
     *
     * <p>隐私边界（本功能的设计要点，也是对象级鉴权的延伸）：
     * <ul>
     *   <li>只有当前节点处理人能调用，其余一律 403 并写 DENIED 审计；</li>
     *   <li>比对在服务端完成：解密当前申请与候选申请的原因后计算余弦相似度；</li>
     *   <li>接口只返回相似度分值与脱敏元信息（假别/起止时间/状态/单号），
     *       不返回原因明文，不返回同学姓名——判断"是否套模板/重复请假"
     *       只需要分值与时间线，不需要看到别人怎么写的；</li>
     *   <li>审计只写原因指纹（fingerprint），不落明文；</li>
     *   <li>高分仅作提示，不自动拒批或降权，最终判断留给审批人。</li>
     * </ul>
     */
    public Map<String, Object> similarRequests(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        ApprovalStep step = currentStepOf(req);
        boolean allowed = step != null && rev != null && scopeService.canHandleStep(me.getId(),
                step.getApproverRoleCodeSnapshot(), step.getAssignedUserId(),
                rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot());
        if (!allowed) {
            audit(me, "REASON_SIMILAR_VIEW", req.getId(), "DENIED", "非当前节点处理人");
            throw new BusinessException(403, "仅当前节点审批人可查看相似申请提示");
        }
        String currentReason = decryptReason(rev);
        if (currentReason == null) {
            // 原因为空或密文解不开（如演示密钥更换过）：无法比对，如实返回空结果而非报错
            audit(me, "REASON_SIMILAR_VIEW", req.getId(), "SUCCESS", "no-comparable-reason");
            return emptySimilarResult();
        }
        LocalDateTime from = now().minusDays(SIMILAR_LOOKBACK_DAYS);
        Long studentId = req.getStudentId();
        List<Map<String, Object>> own = similarOf(
                requestMapper.selectOwnRecentReasons(studentId, req.getId(), from, SIMILAR_CANDIDATE_LIMIT),
                currentReason, "OWN");
        List<Map<String, Object>> cls = rev.getClassIdSnapshot() == null ? List.of()
                : similarOf(requestMapper.selectClassRecentReasons(rev.getClassIdSnapshot(), studentId,
                        req.getId(), from, SIMILAR_CANDIDATE_LIMIT), currentReason, "CLASS");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("threshold", ReasonSimilarityService.DEFAULT_THRESHOLD);
        result.put("lookbackDays", SIMILAR_LOOKBACK_DAYS);
        result.put("ownCount", own.size());
        result.put("classCount", cls.size());
        result.put("ownItems", own);
        result.put("classItems", cls);
        audit(me, "REASON_SIMILAR_VIEW", req.getId(), "SUCCESS",
                "own=" + own.size() + ",class=" + cls.size()
                        + ",fp=" + similarityService.fingerprint(currentReason));
        return result;
    }

    private Map<String, Object> emptySimilarResult() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("threshold", ReasonSimilarityService.DEFAULT_THRESHOLD);
        result.put("lookbackDays", SIMILAR_LOOKBACK_DAYS);
        result.put("ownCount", 0);
        result.put("classCount", 0);
        result.put("ownItems", List.of());
        result.put("classItems", List.of());
        return result;
    }

    /** 解密候选原因、算相似度、按阈值过滤并按分值倒序取前 N 条；输出不含原因明文与姓名。 */
    private List<Map<String, Object>> similarOf(List<Map<String, Object>> rows, String currentReason, String scope) {
        List<Map<String, Object>> hits = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String candidate = decryptReasonRow(row);
            if (candidate == null) {
                continue;
            }
            double score = similarityService.similarity(currentReason, candidate);
            if (score < ReasonSimilarityService.DEFAULT_THRESHOLD) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("requestId", row.get("requestId"));
            item.put("requestNo", row.get("requestNo"));
            item.put("status", row.get("status"));
            item.put("typeName", row.get("typeName"));
            item.put("startTime", row.get("startTime"));
            item.put("endTime", row.get("endTime"));
            item.put("createdAt", row.get("createdAt"));
            item.put("scope", scope);
            item.put("similarity", Math.round(score * 10000.0) / 10000.0);
            hits.add(item);
        }
        hits.sort(Comparator.comparingDouble(
                (Map<String, Object> m) -> ((Number) m.get("similarity")).doubleValue()).reversed());
        return hits.size() > SIMILAR_TOP_N ? new ArrayList<>(hits.subList(0, SIMILAR_TOP_N)) : hits;
    }

    /** 行内密文解密：单条失败只跳过该条，不拖垮整个提示接口（与 decryptReason 同一容错口径）。 */
    private String decryptReasonRow(Map<String, Object> row) {
        ReasonCipherService cipher = cipherProvider.getIfAvailable();
        if (cipher == null || !(row.get("reasonCiphertext") instanceof byte[] bytes) || bytes.length == 0) {
            return null;
        }
        if (!(row.get("reasonNonce") instanceof byte[] nonceBytes)
                || !(row.get("requestId") instanceof Number reqNum)
                || !(row.get("revisionNo") instanceof Number revNum)) {
            return null;
        }
        try {
            byte[] plain = cipher.decrypt(new ReasonCipherService.Ciphertext(bytes, nonceBytes),
                    reqNum.longValue(), revNum.intValue());
            return new String(plain, StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ===================== 退回后重新提交 =====================

    /**
     * 退回补充后，学生修改内容并重新提交。
     *
     * <p>语义：生成新版本（revision_no + 1）与新审批轮次（round_no + 1），
     * 按新内容重新计算时长与审批链。起始层级由上一轮的退回指令决定：
     * <ul>
     *   <li>无退回指令 → 从第 1 级重新审批（全部重审）；</li>
     *   <li>退回到第 N 级 → 从第 N 级开始重审，第 1..N-1 级沿用上一轮结果（记为 AUTO_PASS）。</li>
     * </ul>
     * 上一轮的审批节点保留为历史，剩余未处理节点关闭。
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
        LeaveRequestRevision previousRevision = revisionOf(req);
        if (dto.getStartTime() == null || dto.getEndTime() == null) {
            throw new BusinessException("开始时间和结束时间不能为空");
        }
        if (dto.getEndTime().isBefore(dto.getStartTime())) {
            throw new BusinessException("结束时间不能早于开始时间");
        }
        double days = effectiveDays(dto.getStartTime(), dto.getEndTime(), dto.getPeriodSlot());
        if (days > 366) {
            throw new BusinessException(400, "请假时长超出系统限制（最多 366 个自然日）");
        }
        LocalDateTime start = dto.getStartTime();
        LocalDateTime end = dto.getEndTime();
        if (start.toLocalDate().isBefore(LocalDate.now(clock))) {
            throw new BusinessException(400, "开始日期不能早于今天");
        }
        validateOffCampus(dto);
        validatePeriodSlot(dto);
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
        // 消费上一轮留下的退回指令：无指令则全链重审，有指令则从目标层级开始重审
        int restartLevel = resolveRestartLevel(req, chain.tiers().size());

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
        rev.setStartTime(start);
        rev.setEndTime(end);
        rev.setLeaveDate(start.toLocalDate());
        rev.setDurationDays(days);
        rev.setPeriodSlot(dto.getPeriodSlot());
        rev.setDurationPolicyVersion("NATURAL_DAY_INCLUSIVE_V1");
        applyOffCampus(rev, dto);
        PeriodSummary summary = summarizePeriods(me.getId(), start, end);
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

        // 退回补充的材料必须随新版本一起保留，否则下一轮审批人看不到原诊断证明。
        if (previousRevision != null) {
            attachmentService.copyToRevision(previousRevision.getId(), rev.getId(), me.getId());
        }

        int stepNo = 1;
        // 退回并指定节点：本轮从 restartLevel 级开始重审，第 1..restartLevel-1 级沿用上一轮结果。
        // 沿用节点写成 AUTO_PASS 而非留空——留空会被当成"待处理"，
        // 既会在审批人待办里出现幽灵节点，也会让时间线把已通过的环节显示成未办理。
        for (ApprovalRule tier : chain.tiers()) {
            ApprovalStep step = new ApprovalStep();
            step.setRequestId(req.getId());
            step.setRevisionId(rev.getId());
            step.setRoundNo(newRoundNo);
            step.setStepNo(stepNo);
            step.setRuleId(tier.getId());
            step.setRuleSetVersion(tier.getRuleSetVersion());
            step.setApproverRoleId(tier.getApproverRoleId());
            step.setApproverRoleCodeSnapshot(roleCodeOf(tier.getApproverRoleId()));
            step.setVisibleReason(tier.getVisibleReason());
            step.setVisibleAttachment(tier.getVisibleAttachment());
            step.setAssignedAt(now());
            if (stepNo < restartLevel) {
                step.setAction("AUTO_PASS");
                step.setActedAt(now());
                step.setComment("上一轮第 " + stepNo + " 级已审批通过，本轮沿用");
            }
            stepMapper.insert(step);
            stepNo++;
        }

        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .eq(LeaveRequest::getStatus, "RETURNED")
                .set(LeaveRequest::getStatus, "PENDING")
                .set(LeaveRequest::getCurrentRevisionNo, newRevisionNo)
                .set(LeaveRequest::getCurrentRoundNo, newRoundNo)
                .set(LeaveRequest::getCurrentStepNo, restartLevel)
                .setSql("return_target_level = NULL"));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        // 上一轮剩余未处理节点关闭，历史轮次不留“待处理”假象
        cancelOpenSteps(req.getId(), req.getCurrentRoundNo());
        String reuseNote = restartLevel > 1
                ? "（第 1.." + (restartLevel - 1) + " 级沿用上一轮结果）"
                : "";
        String downgradeNote = (req.getReturnTargetLevel() != null && req.getReturnTargetLevel() > 0
                && req.getReturnTargetLevel() > chain.tiers().size())
                ? "；原退回目标第 " + req.getReturnTargetLevel() + " 级超出修改后的审批链长度，已降级为全链重审"
                : "";
        audit(me, "LEAVE_RESUBMIT", req.getId(), "SUCCESS",
                "第 " + newRoundNo + " 轮提交，版本 v" + newRevisionNo + "，时长 " + days + " 自然日，"
                        + "从第 " + restartLevel + " 级开始重审" + reuseNote + downgradeNote);
        notificationService.notify(me.getId(), "LEAVE_RESUBMIT", "申请已重新提交",
                "单号 " + req.getRequestNo() + " 已从第 " + restartLevel + " 级重新审批" + reuseNote,
                "LEAVE_REQUEST", req.getId(),
                "LEAVE_RESUBMIT:" + req.getId() + ":" + newRoundNo);
    }

    /** 审批人已办：审批节点 + 销假核验合并后统一分页，按处理时间倒序。 */
    public Map<String, Object> handled(LoginUser login, Integer pageParam, Integer sizeParam,
                                       String typeName, String className, LocalDate from, LocalDate to) {
        SysUser me = requireCurrentUser(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        long offset = (long) (page - 1) * size;

        LocalDateTime fromTime = from == null ? null : from.atStartOfDay();
        LocalDateTime toTime = to == null ? null : to.plusDays(1).atStartOfDay();
        long total = handledMapper.count(me.getId(), typeName, className, fromTime, toTime);
        List<Map<String, Object>> items = handledMapper.selectPage(me.getId(), offset, size, typeName, className, fromTime, toTime);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        if (page == 1) {
            List<Map<String, Object>> options = handledMapper.selectOptions(me.getId());
            data.put("typeOptions", options.stream().map(r -> r.get("typeName")).filter(Objects::nonNull).distinct().sorted().toList());
            data.put("classOptions", options.stream().map(r -> r.get("className")).filter(Objects::nonNull).distinct().sorted().toList());
        }
        return data;
    }

    /** 待销假：假期已结束但学生尚未确认返校，供辅导员催办。 */
    public Map<String, Object> checkInOverdue(LoginUser login, Integer pageParam, Integer sizeParam) {
        return checkInOverdue(login, pageParam, sizeParam, null, null, null);
    }

    public Map<String, Object> checkInOverdue(LoginUser login, Integer pageParam, Integer sizeParam,
                                               String typeName, String className, Long requestId) {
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
        data.put("items", recordMapper.selectCheckInOverdue(ids, offset, size, typeName, className, requestId));
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", recordMapper.countCheckInOverdue(ids, typeName, className, requestId));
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
        // 退回并指定节点：校验目标层级并写进主表，作为 RETURN 与 resubmit 之间的待消费指令。
        // 校验必须在写库之前，否则非法指令会残留在申请上，把重提流程导向错误层级。
        Integer returnTargetLevel = null;
        if ("RETURN".equals(action)) {
            returnTargetLevel = validateReturnTarget(req, step, dto.getReturnTargetLevel());
        } else if (dto.getReturnTargetLevel() != null && dto.getReturnTargetLevel() > 0) {
            throw new BusinessException(400, "仅退回操作可指定退回到的目标层级");
        }
        // 请假区间已经结束的单子不再允许“通过”：否则会出现批完即过期、
        // 永远进不了 ON_LEAVE 的死状态。驳回/退回仍允许，便于清理积压。
        if ("APPROVE".equals(action) && rev.getEndTime() != null && rev.getEndTime().isBefore(now())) {
            throw new BusinessException(409, "该申请的请假时间已结束，不能再批准，请驳回或退回");
        }
        // 病假需要诊断证明：前端在提交前拦截，后端在首级通过时再兜底，
        // 防止直接调用 API 绕过前端上传校验。
        if ("APPROVE".equals(action) && Integer.valueOf(1).equals(step.getStepNo())) {
            LeaveType type = typeMapper.selectById(rev.getLeaveTypeId());
            if (type != null && Integer.valueOf(1).equals(type.getNeedAttachment())
                    && !attachmentService.hasAttachment(rev.getId())) {
                throw new BusinessException(400, "病假需先上传诊断证明后再提交审批");
            }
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
                newStatus = nextStatusAfterApprove(rev.getDurationDays(), rev.getLeaveTypeId(),
                        next != null, step.getRuleSetVersion());
                newStepNo = next == null ? null : next.getStepNo();
            }
            default -> throw new BusinessException("审批动作非法");
        }

        LambdaUpdateWrapper<LeaveRequest> reqWrapper = new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .eq(LeaveRequest::getStatus, "PENDING")
                .set(LeaveRequest::getStatus, newStatus)
                .set(LeaveRequest::getCurrentStepNo, newStepNo)
                .set(LeaveRequest::getReturnTargetLevel, returnTargetLevel);
        int reqRows = requestMapper.update(null, reqWrapper);
        if (reqRows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        audit(me, "LEAVE_APPROVE_" + action, req.getId(), "SUCCESS",
                "节点 " + step.getStepNo() + " 处理为 " + action
                        + (returnTargetLevel == null ? "" : "，退回到第 " + returnTargetLevel + " 级"));

        // 驳回/退回后本轮不会再有节点被处理，剩余未处理节点直接关闭
        if ("REJECT".equals(action) || "RETURN".equals(action)) {
            cancelOpenSteps(req.getId(), step.getRoundNo());
        }

        String title;
        if ("REJECT".equals(action)) {
            title = "请假申请被驳回";
        } else if ("RETURN".equals(action)) {
            title = "申请被退回补充";
        } else if ("REFERRED".equals(newStatus)) {
            title = "申请已转休学办理";
        } else if ("APPROVED".equals(newStatus)) {
            title = "请假申请已批准";
        } else {
            title = "审批已通过，进入下一级";
        }
        // 退回指定节点时必须让学生知道要退回给谁，否则无法判断该改什么再提交
        String notifyContent = returnTargetLevel == null
                ? "单号 " + req.getRequestNo() + "：" + title
                : "单号 " + req.getRequestNo() + "：" + title
                        + "（已退回第 " + returnTargetLevel + " 级审批人，重新提交后从该级重审）";
        notificationService.notify(req.getStudentId(), "LEAVE_APPROVE", title,
                notifyContent, "LEAVE_REQUEST", req.getId(),
                "LEAVE_APPROVE:" + req.getId() + ":" + step.getRoundNo() + ":"
                        + step.getStepNo() + ":" + action);

        // 续假通过后，把原申请的批准期限同步延长；否则查出勤时原单仍是旧期限
        if ("APPROVED".equals(newStatus) && req.getParentRequestId() != null) {
            extendParent(req.getParentRequestId(), rev, me);
            notificationService.notify(req.getStudentId(), "LEAVE_RENEW_EXTEND", "续假已批准",
                    "单号 " + req.getRequestNo() + " 已批准，原请假单期限已延长",
                    "LEAVE_REQUEST", req.getParentRequestId(),
                    "LEAVE_RENEW_EXTEND:" + req.getId());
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
        if (!List.of("APPROVED", "ON_LEAVE").contains(parent.getStatus())) {
            throw new BusinessException(409, "原申请已不在有效状态，不能延长");
        }
        LeaveRequestRevision parentRev = revisionOf(parent);
        if (parentRev == null) {
            return;
        }
        if (!childRev.getEndTime().isAfter(parentRev.getEndTime())) {
            return;
        }
        LocalDateTime newEnd = childRev.getEndTime();
        PeriodSummary summary = summarizePeriods(parent.getStudentId(), parentRev.getStartTime(), newEnd);
        // 按「父单开始 → 新结束」整体重算天数；父单的时段/离校/去向保持不变，不被子单覆盖。
        // 口径与 effectiveDays 一致：跨度 <24h 计 0.5 天，否则按自然日含首尾。
        Duration extendedSpan = Duration.between(parentRev.getStartTime(), newEnd);
        double extendedDays = extendedSpan.toMinutes() < MINUTES_PER_DAY
                ? MIN_DAYS : naturalDays(parentRev.getStartTime(), newEnd);
        revisionMapper.update(null, new LambdaUpdateWrapper<LeaveRequestRevision>()
                .eq(LeaveRequestRevision::getId, parentRev.getId())
                .set(LeaveRequestRevision::getEndTime, newEnd)
                .set(LeaveRequestRevision::getDurationDays, extendedDays)
                .set(LeaveRequestRevision::getPeriodCount, summary.periods())
                .set(LeaveRequestRevision::getLeaveCourses, summary.courseNames())
                .set(LeaveRequestRevision::getScheduleMissing, summary.scheduleMissing() ? 1 : 0));
        audit(operator, "LEAVE_RENEW_EXTEND", parentId, "SUCCESS",
                "续假通过，原申请期限由 " + parentRev.getEndTime() + "（" + parentRev.getDurationDays()
                        + " 天）延长至 " + newEnd + "（" + extendedDays + " 天）");
    }

    /** 定时任务调用：把已开始且尚未结束的已批准申请置为「休假中」。 */
    @Transactional
    public int promoteApprovedToOnLeave(int limit) {
        List<Long> ids = requestMapper.selectPromotable(now(), Math.max(1, limit));
        int changed = 0;
        for (Long id : ids) {
            changed += requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                    .eq(LeaveRequest::getId, id)
                    .eq(LeaveRequest::getStatus, "APPROVED")
                    .set(LeaveRequest::getStatus, "ON_LEAVE"));
        }
        return changed;
    }

    /**
     * 定时任务调用：不离校申请（off_campus=NO）无需办理销假，假期结束后由系统自动办结为
     * COMPLETED，避免这类单永久滞留、被逾期/提醒列表错误收录。
     */
    @Transactional
    public int autoFinishNoOffCampus(int limit) {
        List<Long> ids = requestMapper.selectAutoFinishable(now(), Math.max(1, limit));
        int changed = 0;
        for (Long id : ids) {
            LeaveRequest req = requestMapper.selectById(id);
            if (req == null) {
                continue;
            }
            LeaveRequestRevision rev = revisionOf(req);
            if (rev == null || !OFF_CAMPUS_NO.equals(rev.getOffCampus())) {
                continue;
            }
            int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                    .eq(LeaveRequest::getId, id)
                    .in(LeaveRequest::getStatus, List.of("APPROVED", "ON_LEAVE"))
                    .set(LeaveRequest::getStatus, "COMPLETED"));
            if (rows > 0) {
                changed += rows;
                audit(null, "LEAVE_AUTO_FINISH", id, "SUCCESS", "不离校申请假期结束，系统自动办结");
                notificationService.notify(req.getStudentId(), "LEAVE_AUTO_FINISH", "申请已办结",
                        "单号 " + req.getRequestNo() + " 假期已结束，无需销假，系统已自动办结",
                        "LEAVE_REQUEST", id, "LEAVE_AUTO_FINISH:" + id);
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
        assertNoPendingRenewal(req);
        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .in(LeaveRequest::getStatus, List.of("PENDING", "APPROVED"))
                .set(LeaveRequest::getStatus, "REVOKED"));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        // 撤销后本轮剩余节点一并关闭，并清空当前节点指针
        cancelOpenSteps(req.getId(), req.getCurrentRoundNo());
        requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .set(LeaveRequest::getCurrentStepNo, null));
        audit(me, "LEAVE_REVOKE", req.getId(), "SUCCESS", "开始前撤销");
        notificationService.notify(req.getStudentId(), "LEAVE_REVOKE", "申请已撤销",
                "单号 " + req.getRequestNo() + " 已在开始前撤销", "LEAVE_REQUEST", req.getId(),
                "LEAVE_REVOKE:" + req.getId());
    }

    /** 归档已销假申请，仅管理员。 */
    @Transactional
    public void archive(LoginUser login, Long requestId) {
        SysUser me = requireCurrentUser(login);
        if (!scopeService.hasRole(me.getId(), "ADMIN")) {
            throw new BusinessException(403, "仅管理员可归档");
        }
        LeaveRequest req = mustGet(requestId);
        // REFERRED（>6 周转休学）也必须有出口：线下办理完成后由管理员登记结果并归档，否则永久挂起
        if (!List.of("COMPLETED", "REJECTED", "REFERRED").contains(req.getStatus())) {
            throw new BusinessException(409, "仅已销假、已驳回或已转介的申请可归档");
        }
        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .in(LeaveRequest::getStatus, List.of("COMPLETED", "REJECTED", "REFERRED"))
                .set(LeaveRequest::getStatus, "ARCHIVED")
                .set(LeaveRequest::getArchivedAt, now())
                .set(LeaveRequest::getArchivedBy, me.getId()));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        // 归档后旧轮次残留的未处理节点一并关闭，避免 steps 接口长期显示“未处理”
        cancelOpenSteps(req.getId(), req.getCurrentRoundNo());
        audit(me, "LEAVE_ARCHIVE", req.getId(), "SUCCESS",
                "REFERRED".equals(req.getStatus()) ? "转介结果已线下登记，申请归档" : "已销假/已驳回申请归档");
        notificationService.notify(req.getStudentId(), "LEAVE_ARCHIVE", "申请已归档",
                "单号 " + req.getRequestNo() + " 已完成归档，可只读查询", "LEAVE_REQUEST", req.getId(),
                "LEAVE_ARCHIVE:" + req.getId());
    }

    /**
     * 终态单据自动归卷：把「已销假 / 已驳回 / 已转介」且最后更新时间早于 {@code autoDays} 天的申请批量置为 ARCHIVED。
     *
     * <p>为什么不靠人工一条条点：归档只是把办完的单据移出流转视图，是"到点收卷"的机械动作，
     * 让管理员一条条点 500 多条例行单既没有判断价值，也容易漏。这里由定时任务调用，
     * 审计以系统身份（operatorId 为空）留痕，异常/失败不影响主流程。
     *
     * @return 本次归档条数
     */
    @Transactional
    public int autoArchiveTerminal(int autoDays, int limit) {
        LocalDateTime deadline = LocalDateTime.now(clock).minusDays(Math.max(0, autoDays));
        List<LeaveRequest> rows = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStatus, ARCHIVABLE_STATUSES)
                .lt(LeaveRequest::getUpdatedAt, deadline)
                .orderByAsc(LeaveRequest::getUpdatedAt)
                .last("limit " + Math.max(1, limit)));
        int done = 0;
        for (LeaveRequest req : rows) {
            if (archiveAsSystem(req)) {
                done++;
            }
        }
        return done;
    }

    /**
     * 管理员"立即归档"批量兜底：把当前全部终态单据一次归卷（不按天数等待）。
     *
     * <p>自动任务已覆盖常规情况，这个入口只用于"等不及定时任务"或批量补录历史数据的场景；
     * 单条归档接口保留，供特例处理。
     */
    @Transactional
    public int archiveAllTerminal(LoginUser login, int limit) {
        SysUser me = requireCurrentUser(login);
        if (!scopeService.hasRole(me.getId(), "ADMIN")) {
            throw new BusinessException(403, "仅管理员可归档");
        }
        List<LeaveRequest> rows = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStatus, ARCHIVABLE_STATUSES)
                .orderByAsc(LeaveRequest::getUpdatedAt)
                .last("limit " + Math.max(1, limit)));
        int done = 0;
        for (LeaveRequest req : rows) {
            int updated = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                    .eq(LeaveRequest::getId, req.getId())
                    .in(LeaveRequest::getStatus, ARCHIVABLE_STATUSES)
                    .set(LeaveRequest::getStatus, "ARCHIVED")
                    .set(LeaveRequest::getArchivedAt, now())
                    .set(LeaveRequest::getArchivedBy, me.getId()));
            if (updated > 0) {
                cancelOpenSteps(req.getId(), req.getCurrentRoundNo());
                audit(me, "LEAVE_ARCHIVE", req.getId(), "SUCCESS", "批量归档终态申请");
                done++;
            }
        }
        return done;
    }

    /** 系统身份归档一条终态申请；条件更新失败（状态已变）返回 false，不抛异常。 */
    private boolean archiveAsSystem(LeaveRequest req) {
        int updated = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .in(LeaveRequest::getStatus, ARCHIVABLE_STATUSES)
                .set(LeaveRequest::getStatus, "ARCHIVED")
                .set(LeaveRequest::getArchivedAt, now())
                .set(LeaveRequest::getArchivedBy, null));
        if (updated == 0) {
            return false;
        }
        cancelOpenSteps(req.getId(), req.getCurrentRoundNo());
        audit(null, "LEAVE_ARCHIVE_AUTO", req.getId(), "SUCCESS", "终态满期自动归档");
        return true;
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
        if ("REFERRED".equals(req.getStatus())) {
            throw new BusinessException(409, "该申请已转教务处线下办理，销假请线下确认");
        }
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可办理销假");
        }
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            throw new BusinessException(409, "申请版本缺失，无法办理销假");
        }
        if (OFF_CAMPUS_NO.equals(rev.getOffCampus())) {
            throw new BusinessException(409, "本次请假未离校，无需办理销假");
        }
        assertNoPendingRenewal(req);
        LocalDateTime reported = dto.getActualReturnTime();
        if (reported.isBefore(rev.getStartTime())) {
            throw new BusinessException("返校时间不能早于请假开始时间");
        }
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
        notificationService.notify(req.getStudentId(), "CHECKIN_STUDENT_CONFIRMED", "已确认返校",
                "单号 " + req.getRequestNo() + " 已提交返校确认，等待辅导员核验",
                "LEAVE_REQUEST", req.getId(), "CHECKIN_STUDENT_CONFIRMED:" + req.getId());
        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", record.getStatus());
        return data;
    }

    /**
     * 教师代登记返校：本班辅导员或管理员为授权范围内申请直接登记实际返校并完成销假。
     *
     * <p>需求 UC-08 允许"申请人或被明确授权的教师"登记返校。生病、失联或不便操作手机的学生
     * 由辅导员代为登记，一步落库为 COMPLETED，并记录代登记人与审计，便于追溯是谁替学生办的。
     */
    @Transactional
    public Map<String, Object> checkInOnBehalf(LoginUser login, Long requestId, CheckInDto dto) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            throw new BusinessException(409, "申请版本缺失，无法登记返校");
        }
        boolean admin = scopeService.hasRole(me.getId(), "ADMIN");
        boolean counselor = scopeService.isCounselorOf(me.getId(), rev.getClassIdSnapshot());
        if (!admin && !counselor) {
            throw new BusinessException(403, "仅本班辅导员或管理员可代登记返校");
        }
        if ("REFERRED".equals(req.getStatus())) {
            throw new BusinessException(409, "该申请已转教务处线下办理，返校结果请线下登记");
        }
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可登记返校");
        }
        if (OFF_CAMPUS_NO.equals(rev.getOffCampus())) {
            throw new BusinessException(409, "本次请假未离校，无需办理销假");
        }
        assertNoPendingRenewal(req);
        LocalDateTime reported = dto.getActualReturnTime();
        if (reported == null) {
            throw new BusinessException("请填写实际返校时间");
        }
        if (reported.isBefore(rev.getStartTime())) {
            throw new BusinessException("返校时间不能早于请假开始时间");
        }
        if (reported.isAfter(now())) {
            throw new BusinessException("返校时间不能晚于当前时间");
        }
        if (recordOf(req.getId()) != null) {
            throw new BusinessException(409, "该申请已存在销假记录，请勿重复登记");
        }

        ReturnRecord record = new ReturnRecord();
        record.setRequestId(req.getId());
        record.setStatus("COMPLETED");
        record.setVerificationMode("COUNSELOR_ON_BEHALF");
        record.setStudentReportedReturnTime(reported);
        record.setActualReturnTime(reported);
        record.setVerificationResult("RETURNED");
        record.setCounselorId(me.getId());
        record.setCounselorVerifiedAt(now());
        record.setCounselorNote(dto.getNote());
        record.setCreatedBy(me.getId());
        record.setVersion(1L);
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(409, "该申请已存在销假记录，请勿重复登记");
        }
        int rows = requestMapper.update(null, new LambdaUpdateWrapper<LeaveRequest>()
                .eq(LeaveRequest::getId, req.getId())
                .in(LeaveRequest::getStatus, List.of("APPROVED", "ON_LEAVE"))
                .set(LeaveRequest::getStatus, "COMPLETED"));
        if (rows == 0) {
            throw new BusinessException(409, "申请状态已变更，请刷新后重试");
        }
        appendEvent(record, "COUNSELOR_ON_BEHALF", me, "RETURNED", reported, dto.getNote());
        appendEvent(record, "RETURN_COMPLETED", me, "RETURNED", reported, null);
        audit(me, "CHECKIN_ON_BEHALF", req.getId(), "SUCCESS",
                "由 " + me.getRealName() + " 代学生登记返校并完成销假");
        notificationService.notify(req.getStudentId(), "CHECKIN_COMPLETED", "销假已完成（教师代登记）",
                "单号 " + req.getRequestNo() + "：辅导员已代你登记返校，销假完成",
                "LEAVE_REQUEST", req.getId(), "CHECKIN_ON_BEHALF:" + req.getId());

        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", record.getStatus());
        data.put("requestStatus", "COMPLETED");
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
        if (verifiedTime != null && rev != null && verifiedTime.isBefore(rev.getStartTime())) {
            throw new BusinessException("核实返校时间不能早于请假开始时间");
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
        notificationService.notify(req.getStudentId(), completed ? "CHECKIN_COMPLETED" : "CHECKIN_FOLLOW_UP",
                completed ? "销假已完成" : "辅导员已登记跟进结果",
                "单号 " + req.getRequestNo() + "："
                        + (completed ? "销假完成" : "辅导员已登记跟进结果，申请尚未结案"),
                "LEAVE_REQUEST", req.getId(),
                "CHECKIN_VERIFY:" + req.getId() + ":" + record.getVersion());
        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", update.getStatus());
        if (completed) {
            data.put("requestStatus", "COMPLETED");
        }
        return data;
    }

    /**
     * 逾期人工核实：返校后三日内未完成销假时，辅导员核实并登记处理结果。
     *
     * <p>没有销假记录时，创建 verification_mode=COUNSELOR_OVERDUE_MANUAL 的记录；
     * 已有 WAITING_COUNSELOR/FOLLOW_UP 记录时按 version 条件更新。只有 RETURNED 才结案。
     */
    @Transactional
    public Map<String, Object> overdueReview(LoginUser login, Long requestId, VerifyReturnDto dto) {
        SysUser me = requireCurrentUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!List.of("APPROVED", "ON_LEAVE").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可办理销假");
        }
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            throw new BusinessException(409, "申请版本缺失，无法核实");
        }
        if (OFF_CAMPUS_NO.equals(rev.getOffCampus())) {
            throw new BusinessException(409, "本次请假未离校，无需办理销假");
        }
        if (!scopeService.isCounselorOf(me.getId(), rev.getClassIdSnapshot())) {
            throw new BusinessException(403, "仅该班级辅导员可核实");
        }
        ReturnRecord record = recordOf(req.getId());
        if (record != null && "COMPLETED".equals(record.getStatus())) {
            throw new BusinessException(409, "该销假记录已完成");
        }
        LocalDateTime dueBase = record != null && record.getStudentConfirmedAt() != null
                ? record.getStudentConfirmedAt() : rev.getEndTime();
        if (dueBase.plusDays(3).isAfter(now())) {
            throw new BusinessException(409, "未到返校后三日，暂不能走逾期核实");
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
        if (verifiedTime != null && rev != null && verifiedTime.isBefore(rev.getStartTime())) {
            throw new BusinessException("核实返校时间不能早于请假开始时间");
        }
        if (verifiedTime != null && verifiedTime.isBefore(rev.getStartTime())) {
            throw new BusinessException("核实返校时间不能早于请假开始时间");
        }

        boolean completed = "RETURNED".equals(result);
        if (record == null) {
            record = new ReturnRecord();
            record.setRequestId(req.getId());
            record.setStatus(completed ? "COMPLETED" : "FOLLOW_UP");
            record.setVerificationMode("COUNSELOR_OVERDUE_MANUAL");
            record.setActualReturnTime(completed ? verifiedTime : null);
            record.setVerificationResult(result);
            record.setCounselorId(me.getId());
            record.setCounselorVerifiedAt(now());
            record.setCounselorNote(dto.getNote());
            record.setCreatedBy(me.getId());
            record.setVersion(0L);
            try {
                recordMapper.insert(record);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(409, "销假记录已被并发创建，请刷新后重试");
            }
        } else {
            if (!List.of("WAITING_COUNSELOR", "FOLLOW_UP").contains(record.getStatus())) {
                throw new BusinessException(409, "该销假记录已处理");
            }
            ReturnRecord update = new ReturnRecord();
            update.setId(record.getId());
            update.setStatus(completed ? "COMPLETED" : "FOLLOW_UP");
            update.setVerificationResult(result);
            update.setCounselorId(me.getId());
            update.setCounselorVerifiedAt(now());
            update.setCounselorNote(dto.getNote());
            update.setActualReturnTime(completed ? verifiedTime : null);
            update.setVersion(record.getVersion() == null ? 1L : record.getVersion() + 1);
            int rows = recordMapper.update(update, new LambdaUpdateWrapper<ReturnRecord>()
                    .eq(ReturnRecord::getId, record.getId())
                    .eq(ReturnRecord::getVersion, record.getVersion())
                    .in(ReturnRecord::getStatus, List.of("WAITING_COUNSELOR", "FOLLOW_UP")));
            if (rows == 0) {
                throw new BusinessException(409, "销假记录已被处理，请勿重复操作");
            }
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
        appendEvent(record, "OVERDUE_REVIEWED", me, result,
                verifiedTime != null ? verifiedTime : record.getStudentReportedReturnTime(), dto.getNote());
        if (completed) {
            appendEvent(record, "RETURN_COMPLETED", me, result, verifiedTime, null);
        }
        audit(me, "CHECKIN_OVERDUE_REVIEW", req.getId(), "SUCCESS",
                completed ? "逾期核实确认已返校，销假完成" : "逾期核实登记跟进结果");
        notificationService.notify(req.getStudentId(), completed ? "CHECKIN_COMPLETED" : "CHECKIN_FOLLOW_UP",
                completed ? "逾期核验后销假已完成" : "辅导员已登记逾期核实结果",
                "单号 " + req.getRequestNo() + "："
                        + (completed ? "辅导员核实已返校，销假完成" : "辅导员已登记跟进结果，申请尚未结案"),
                "LEAVE_REQUEST", req.getId(),
                "CHECKIN_OVERDUE_REVIEW:" + req.getId() + ":" + record.getVersion());
        Map<String, Object> data = new HashMap<>();
        data.put("returnRecordId", record.getId());
        data.put("status", completed ? "COMPLETED" : "FOLLOW_UP");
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
        return checkInPending(login, pageParam, pageSizeParam, null, null, null);
    }

    public Map<String, Object> checkInPending(LoginUser login, Integer pageParam, Integer pageSizeParam,
                                               String typeName, String className, Long requestId) {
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
        List<Long> ids = new ArrayList<>(classIds);
        data.put("items", recordMapper.selectCheckInPending(ids, offset, pageSize, typeName, className, requestId));
        data.put("page", page);
        data.put("pageSize", pageSize);
        data.put("total", recordMapper.countCheckInPending(ids, typeName, className, requestId));
        return data;
    }

    // ===================== 内部：路由与视图 =====================

    /** 不足半天的时长下限（天）；落库约束同样为 0.5。 */
    private static final double MIN_DAYS = 0.5;
    /** 一天的分钟数：跨度满 24:00:00 即按自然日计，不再算半天。 */
    private static final int MINUTES_PER_DAY = 24 * 60;

    /** 自然日含首尾：同日为 1 天，周末与法定节假日不扣除。 */
    private int naturalDays(LocalDateTime start, LocalDateTime end) {
        return (int) (ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1);
    }

    /**
     * 有效请假时长（已确认口径，2026-12-11）：
     * <ul>
     *   <li>时间跨度 &lt; 24 小时：计 0.5 天；</li>
     *   <li>正好 24:00:00 及 ≥24 小时：按自然日含首尾计算，不按 24h 倍数向上取整。</li>
     * </ul>
     * {@code periodSlot} 仅保留为旧单据兼容字段，不再参与半天判定。
     * 审批链档位、时长统计、末级休学判定统一使用这一口径，避免前端/统计各自折算。
     */
    private double effectiveDays(LocalDateTime start, LocalDateTime end, String periodSlot) {
        Duration span = Duration.between(start, end);
        if (span.toMinutes() < MINUTES_PER_DAY) {
            return MIN_DAYS;
        }
        return naturalDays(start, end);
    }

    /** 校验班次合法；非空班次必须是单日单时段（起止同日），空值归一为 null 表示全天。 */
    private void validatePeriodSlot(LeaveRequestDto dto) {
        String slot = dto.getPeriodSlot();
        if (slot == null || slot.isBlank()) {
            dto.setPeriodSlot(null);
            return;
        }
        if (!PERIOD_SLOTS.contains(slot)) {
            throw new BusinessException("请假时段取值非法");
        }
        if (!dto.getStartTime().toLocalDate().equals(dto.getEndTime().toLocalDate())) {
            throw new BusinessException("单时段请假只能选择同一天的上午/下午/晚上");
        }
    }

    private void validateOffCampus(LeaveRequestDto dto) {
        boolean yes = OFF_CAMPUS_YES.equals(dto.getOffCampus());
        boolean no = OFF_CAMPUS_NO.equals(dto.getOffCampus());
        if (!yes && !no) {
            throw new BusinessException("请选择是否离校");
        }
        if (!yes) {
            dto.setDepartureTime(null);
            dto.setPlannedReturnTime(null);
            dto.setDestination(null);
            return;
        }
        // 业务口径：离校/返校时刻与请假起止本就一致，离校时间与计划返校时间由服务端按起止时间兜底，
        // 不再要求前端单独填报；这里只校验外出地点。
        if (dto.getDestination() == null || dto.getDestination().isBlank()) {
            throw new BusinessException("离校时必须填写外出地点");
        }
    }

    private void applyOffCampus(LeaveRequestRevision rev, LeaveRequestDto dto) {
        rev.setOffCampus(dto.getOffCampus());
        if (OFF_CAMPUS_YES.equals(dto.getOffCampus())) {
            // 离校时刻 = 请假开始，计划返校时刻 = 请假结束（合并口径，避免学生重复填写）。
            rev.setDepartureTime(rev.getStartTime());
            rev.setPlannedReturnTime(rev.getEndTime());
        } else {
            rev.setDepartureTime(null);
            rev.setPlannedReturnTime(null);
        }
        rev.setDestination(dto.getDestination());
    }

    private String slotLabel(String slot) {
        return switch (slot == null ? "" : slot) {
            case "MORNING" -> "上午";
            case "AFTERNOON" -> "下午";
            case "EVENING" -> "晚上";
            // 自由时段申请没有班次，页面会回退展示起止时间；这里给空串避免出现"未知时段"
            default -> "";
        };
    }

    private String limitText(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max);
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
        return new PeriodSummary(periods, names.isEmpty() ? null : limitText(String.join("、", names), 500), false);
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
    /**
     * 申请页审批链预览：按假别与天数返回将经过的审批层级（只读，不生成节点、不写库）。
     * 天数/假别未选或无匹配规则时返回空链，由前端提示，不阻断填写。
     */
    public Map<String, Object> previewRoute(LocalDateTime start, LocalDateTime end, Long leaveTypeId) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new BusinessException("结束时间必须晚于开始时间");
        }
        return previewRoute(effectiveDays(start, end, null), leaveTypeId);
    }

    public Map<String, Object> previewRoute(double days, Long leaveTypeId) {
        List<Map<String, Object>> tiers = new ArrayList<>();
        boolean referral = false;
        String referralTarget = null;
        try {
            RouteChain chain = routeChain(days, leaveTypeId);
            for (ApprovalRule tier : chain.tiers()) {
                SysRole role = tier.getApproverRoleId() == null ? null : roleMapper.selectById(tier.getApproverRoleId());
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("roleCode", role == null ? null : role.getRoleCode());
                m.put("roleName", role == null ? null : role.getRoleName());
                tiers.add(m);
            }
            referral = chain.referral();
            referralTarget = chain.referralTarget();
        } catch (BusinessException e) {
            // 无匹配规则：空链
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", days);
        data.put("tiers", tiers);
        data.put("referral", referral);
        data.put("referralTarget", referralTarget);
        return data;
    }

    private RouteChain routeChain(double days, Long leaveTypeId) {
        return routeChain(days, leaveTypeId, null);
    }

    /** 指定规则版本的路由；审批末级判定使用该申请节点快照的版本，避免规则更新后改变在途单结论。 */
    private RouteChain routeChain(double days, Long leaveTypeId, Integer ruleSetVersion) {
        List<ApprovalRule> rules = effectiveRules(leaveTypeId, ruleSetVersion);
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
        return effectiveRules(leaveTypeId, null);
    }

    private List<ApprovalRule> effectiveRules(Long leaveTypeId, Integer ruleSetVersion) {
        LocalDateTime now = now();
        LambdaQueryWrapper<ApprovalRule> wrapper = new LambdaQueryWrapper<ApprovalRule>()
                .eq(ApprovalRule::getEnabled, 1)
                .and(w -> w.isNull(ApprovalRule::getLeaveTypeId).or()
                        .eq(ApprovalRule::getLeaveTypeId, leaveTypeId))
                .le(ApprovalRule::getEffectiveFrom, now)
                .and(w -> w.isNull(ApprovalRule::getEffectiveTo)
                        .or().gt(ApprovalRule::getEffectiveTo, now));
        if (ruleSetVersion != null) {
            wrapper.eq(ApprovalRule::getRuleSetVersion, ruleSetVersion);
        }
        return ruleMapper.selectList(wrapper);
    }

    /** 该层级的起始时长是否已达到（按 min_inclusive 决定是否含等号）。 */
    private boolean lowerBoundReached(ApprovalRule rule, double days) {
        return Integer.valueOf(1).equals(rule.getMinInclusive())
                ? days >= rule.getMinDays()
                : days > rule.getMinDays();
    }

    /**
     * 某级审批通过后的申请状态：
     * 后面还有节点 → 继续审批中；已是末级 → 超过最长区间转休学（REFERRED），否则通过（APPROVED）。
     *
     * <p>超过 {@value #MAX_ONLINE_LEAVE_DAYS} 天的判定是<b>服务层硬约束</b>，不看规则表：
     * 规则表只决定"经过哪几级"，不决定"线上能不能批完"。这样管理员调整审批规则、
     * 误删 SUSPENSION_REFERRAL 行，也不会把超长假单批成 APPROVED。
     *
     * <p>包级可见，便于单元测试直接验证末级判定。
     */
    String nextStatusAfterApprove(Double durationDays, Long leaveTypeId, boolean hasNextStep) {
        return nextStatusAfterApprove(durationDays, leaveTypeId, hasNextStep, null);
    }

    String nextStatusAfterApprove(Double durationDays, Long leaveTypeId, boolean hasNextStep,
                                  Integer ruleSetVersion) {
        if (hasNextStep) {
            return "PENDING";
        }
        if (durationDays != null && durationDays > MAX_ONLINE_LEAVE_DAYS) {
            return "REFERRED";
        }
        boolean referral = durationDays != null
                && routeChain(durationDays, leaveTypeId, ruleSetVersion).referral();
        return referral ? "REFERRED" : "APPROVED";
    }

    /** 审批链：按序经过的层级 + 末级通过后是否需要转休学办理。 */
    private record RouteChain(List<ApprovalRule> tiers, boolean referral, String referralTarget) {
    }

    private boolean inRange(ApprovalRule rule, double days) {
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
        if (list.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = list.stream().map(LeaveRequest::getId).toList();
        Map<Long, Integer> currentRevisions = new HashMap<>();
        for (LeaveRequest req : list) {
            currentRevisions.put(req.getId(), req.getCurrentRevisionNo());
        }

        Map<Long, LeaveRequestRevision> revisions = new HashMap<>();
        for (LeaveRequestRevision rev : revisionMapper.selectList(
                new LambdaQueryWrapper<LeaveRequestRevision>()
                        .in(LeaveRequestRevision::getRequestId, ids))) {
            Integer want = currentRevisions.get(rev.getRequestId());
            if (want != null && want.equals(rev.getRevisionNo())) {
                revisions.put(rev.getRequestId(), rev);
            }
        }

        Map<String, ApprovalStep> openSteps = new HashMap<>();
        for (ApprovalStep step : stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .in(ApprovalStep::getRequestId, ids)
                .isNull(ApprovalStep::getAction))) {
            openSteps.put(step.getRequestId() + ":" + step.getRoundNo() + ":" + step.getStepNo(), step);
        }

        Map<Long, String> rejectComments = new HashMap<>();
        List<ApprovalStep> acted = stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .in(ApprovalStep::getRequestId, ids)
                .in(ApprovalStep::getAction, List.of("REJECT", "RETURN"))
                .orderByDesc(ApprovalStep::getActedAt));
        for (ApprovalStep step : acted) {
            rejectComments.putIfAbsent(step.getRequestId(), step.getComment());
        }

        List<Map<String, Object>> out = new ArrayList<>(list.size());
        Set<Long> reasonAllowed = reasonVisibleRequestIds(list, revisions, me);
        for (LeaveRequest req : list) {
            ApprovalStep current = openSteps.get(req.getId() + ":" + req.getCurrentRoundNo()
                    + ":" + req.getCurrentStepNo());
            out.add(viewOf(req, revisions.get(req.getId()), me, current,
                    rejectComments.get(req.getId()), reasonAllowed.contains(req.getId())));
        }
        return out;
    }

    /**
     * 批量计算「哪些申请的原因对该用户可见」。
     *
     * <p>规则：本人可见；或当前轮次中存在一个节点，该用户可处理（角色 + 数据范围 + 指定审批人）
     * 且规则 {@code visible_reason=1}。辅导员身份本身不再自动获得原因授权——只有轮到自己审批、
     * 且该级规则允许看原因时才可见，符合"原因按规则授权、最小权限"的要求。
     *
     * <p>已处理的节点同样计入：审批人处理完该单后仍可回看自己依据过的原因。
     */
    private Set<Long> reasonVisibleRequestIds(List<LeaveRequest> list,
                                              Map<Long, LeaveRequestRevision> revisions,
                                              SysUser me) {
        Set<Long> allowed = new HashSet<>();
        if (list.isEmpty()) {
            return allowed;
        }
        Map<Long, Integer> roundOf = new HashMap<>();
        for (LeaveRequest req : list) {
            if (req.getStudentId().equals(me.getId())) {
                allowed.add(req.getId()); // 本人永远可见自己的原因
            }
            if (req.getCurrentRoundNo() != null) {
                roundOf.put(req.getId(), req.getCurrentRoundNo());
            }
        }
        if (roundOf.isEmpty()) {
            return allowed;
        }
        List<ApprovalStep> steps = stepMapper.selectList(new LambdaQueryWrapper<ApprovalStep>()
                .in(ApprovalStep::getRequestId, roundOf.keySet())
                .eq(ApprovalStep::getVisibleReason, 1));
        for (ApprovalStep step : steps) {
            Integer round = roundOf.get(step.getRequestId());
            if (round == null || !round.equals(step.getRoundNo())) {
                continue; // 只认当前轮次，历史轮次不构成授权
            }
            LeaveRequestRevision rev = revisions.get(step.getRequestId());
            if (rev == null) {
                continue;
            }
            if (scopeService.canHandleStep(me.getId(), step.getApproverRoleCodeSnapshot(),
                    step.getAssignedUserId(), rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot())) {
                allowed.add(step.getRequestId());
            }
        }
        return allowed;
    }

    private Map<String, Object> viewOf(LeaveRequest req, LeaveRequestRevision rev, SysUser me) {
        boolean reasonAllowed = reasonVisibleRequestIds(List.of(req),
                rev == null ? Map.of() : Map.of(req.getId(), rev), me).contains(req.getId());
        return viewOf(req, rev, me, currentStepOf(req), lastRejectComment(req.getId()), reasonAllowed);
    }

    private Map<String, Object> viewOf(LeaveRequest req, LeaveRequestRevision rev, SysUser me,
                                       ApprovalStep current, String rejectComment, boolean reasonVisible) {
        boolean own = req.getStudentId().equals(me.getId());
        Long classId = rev == null ? null : rev.getClassIdSnapshot();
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
            m.put("leaveDate", rev.getLeaveDate());
            m.put("periodSlot", rev.getPeriodSlot());
            m.put("periodSlotLabel", slotLabel(rev.getPeriodSlot()));
            m.put("days", rev.getDurationDays());
            m.put("periodCount", rev.getPeriodCount());
            m.put("scheduleMissing", rev.getScheduleMissing());
            m.put("leaveCourses", rev.getLeaveCourses());
            m.put("offCampus", rev.getOffCampus());
            m.put("departureTime", rev.getDepartureTime());
            m.put("plannedReturnTime", rev.getPlannedReturnTime());
            m.put("destination", rev.getDestination());
            m.put("reason", reasonVisible ? decryptReason(rev) : null);
        }
        m.put("rejectReason", rejectComment);
        // 退回指令的关键：退回到第 N 级时学生端要显示"从第 N 级续审"，
        // 而不是一律写"从第 1 级重新开始"（null 表示退回到发起人）。
        m.put("returnTargetLevel", req.getReturnTargetLevel());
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

    /**
     * 校验本人已有生效申请与新时段不重叠。
     *
     * <p>只把 PENDING / APPROVED / ON_LEAVE 视为占用：已驳回、已撤销、已归档、已销假的单
     * 不再占用时间。返回 409 并带上冲突单号，便于学生自己判断该改哪一段。
     */
    private void assertNoOverlap(SysUser me, LocalDateTime start, LocalDateTime end) {
        List<LeaveRequest> active = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getStudentId, me.getId())
                .in(LeaveRequest::getStatus, List.of("PENDING", "APPROVED", "ON_LEAVE")));
        for (LeaveRequest other : active) {
            LeaveRequestRevision otherRev = revisionOf(other);
            if (otherRev == null || otherRev.getStartTime() == null || otherRev.getEndTime() == null) {
                continue;
            }
            if (start.isBefore(otherRev.getEndTime()) && end.isAfter(otherRev.getStartTime())) {
                throw new BusinessException(409,
                        "与已有申请 " + other.getRequestNo() + " 的请假时段重叠，请先撤销或调整时间");
            }
        }
    }

    /**
     * 父单存在待审批的续假时，不允许撤销/销假父单。
     *
     * <p>否则续假末级审批时父单已不在有效状态，extendParent 抛 409，审批人反复点“通过”
     * 都会失败，续假永久卡在待审批。
     */
    private void assertNoPendingRenewal(LeaveRequest parent) {
        long pending = requestMapper.selectCount(new LambdaQueryWrapper<LeaveRequest>()
                .eq(LeaveRequest::getParentRequestId, parent.getId())
                .eq(LeaveRequest::getStatus, "PENDING"));
        if (pending > 0) {
            throw new BusinessException(409, "该申请存在待审批的续假，请先处理续假后再操作");
        }
    }

    private void assertCanView(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return;
        }
        // 归档后仍需可查：管理员可只读查看已归档申请（原因/附件另有独立授权，不随之放开）
        if ("ARCHIVED".equals(req.getStatus()) && scopeService.hasRole(me.getId(), "ADMIN")) {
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
        throw new BusinessException(403, "无权查看该申请");
    }

    /**
     * 关闭某轮次里所有未处理的节点（置 CANCELLED）。
     *
     * <p>撤销、驳回、退回、归档、重提后调用：否则 {@code steps} 接口会一直把这些节点
     * 当作"待处理"返回，审批人列表里也会出现已失效的待办。
     */
    private void cancelOpenSteps(Long requestId, Integer roundNo) {
        if (requestId == null || roundNo == null) {
            return;
        }
        ApprovalStep patch = new ApprovalStep();
        patch.setAction("CANCELLED");
        patch.setActedAt(now());
        patch.setComment("流程已终止，节点自动关闭");
        stepMapper.update(patch, new LambdaUpdateWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, requestId)
                .eq(ApprovalStep::getRoundNo, roundNo)
                .isNull(ApprovalStep::getAction));
    }

    /**
     * 校验「退回并指定节点」的目标层级。
     *
     * <p>规则：
     * <ul>
     *   <li>null 或 0 → 退回到发起人补充材料，学生重新提交后从第 1 级全链重审（默认行为）；</li>
     *   <li>N≥1 必须满足 N &lt; 当前节点，且第 N 级在<b>当前轮次</b>已审批通过。
     *       退回到尚未到达的节点没有意义——那一级还没有人对当前内容负责过，
     *       把它拉回来重审会凭空多出一段无人问责的审批痕迹。</li>
     * </ul>
     *
     * @return 规范化后的目标层级；null 表示退回发起人
     */
    Integer validateReturnTarget(LeaveRequest req, ApprovalStep current, Integer requested) {
        if (requested == null || requested == 0) {
            return null;
        }
        if (requested < 0) {
            throw new BusinessException(400, "退回到的目标层级非法");
        }
        int currentStepNo = current.getStepNo() == null ? 1 : current.getStepNo();
        if (requested >= currentStepNo) {
            throw new BusinessException(400, "只能退回到当前节点之前的层级");
        }
        long approved = stepMapper.selectCount(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, req.getId())
                .eq(ApprovalStep::getRoundNo, current.getRoundNo())
                .eq(ApprovalStep::getStepNo, requested)
                .eq(ApprovalStep::getAction, "APPROVE"));
        if (approved == 0) {
            throw new BusinessException(400, "只能退回到本轮已审批通过的层级");
        }
        return requested;
    }

    /**
     * 解析本轮重新审批的起始层级。
     *
     * <p>语义：
     * <ul>
     *   <li>无退回指令 → 从第 1 级开始，全链重审；</li>
     *   <li>指令为第 N 级 → 从第 N 级开始重审，第 1..N-1 级沿用上一轮结果；</li>
     *   <li>学生修改内容后审批链变短（目标层级超出新链长度）→ 退回指令已无法执行，
     *       降级为从第 1 级全链重审，并在审计与通知中如实说明，不静默改变审批范围。</li>
     * </ul>
     */
    int resolveRestartLevel(LeaveRequest req, int chainSize) {
        Integer target = req.getReturnTargetLevel();
        if (target == null || target <= 0) {
            return 1;
        }
        if (target > chainSize) {
            return 1;
        }
        return target;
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
                + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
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
