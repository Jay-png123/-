package com.leave.approval.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.dto.ApprovalDto;
import com.leave.approval.dto.CheckInDto;
import com.leave.approval.dto.LeaveRequestDto;
import com.leave.approval.dto.VerifyReturnDto;
import com.leave.approval.entity.ApprovalRule;
import com.leave.approval.entity.ApprovalStep;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.LeaveType;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.ReturnRecord;
import com.leave.approval.entity.SysRole;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.ApprovalRuleMapper;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 请假主流程测试（目标模型）。
 *
 * <p>覆盖三类不变量：分级审批路由边界、对象级授权、并发条件更新。
 * 测试使用 Mockito 替换持久层，不连接数据库；真实数据库行为由隔离库端到端验收覆盖。
 */
class LeaveServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String DEMO_KEY =
            "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="; // 32 字节演示密钥（Base64）

    private LeaveRequestMapper requestMapper;
    private LeaveRequestRevisionMapper revisionMapper;
    private ApprovalStepMapper stepMapper;
    private ApprovalRuleMapper ruleMapper;
    private com.leave.approval.mapper.CourseMapper courseMapper;
    private com.leave.approval.mapper.StudentCourseMapper studentCourseMapper;
    private com.leave.approval.mapper.AcademicSectionMapper sectionMapper;
    private LeaveTypeMapper typeMapper;
    private SysUserMapper userMapper;
    private SysRoleMapper roleMapper;
    private ReturnRecordMapper recordMapper;
    private ReturnRecordEventMapper eventMapper;
    private OrgClassMapper orgClassMapper;
    private OrgCollegeMapper orgCollegeMapper;
    private AuditLogMapper auditLogMapper;
    private DataScopeService scopeService;
    private ReasonCipherService cipher;
    private LeaveService service;

    private SysUser student;
    private SysUser counselor;

    @Test
    void sqlFiltersMatchCountsBeforePagination() {
        MybatisConfiguration config = new MybatisConfiguration();
        config.addMapper(HandledMapper.class);
        config.addMapper(ReturnRecordMapper.class);
        config.addMapper(com.leave.approval.mapper.StatsMapper.class);
        Map<String, Object> params = new java.util.HashMap<>();
        params.put("userId", 2L);
        params.put("classIds", List.of(1L, 2L));
        params.put("offset", 15L);
        params.put("size", 15);
        params.put("pageSize", 15);
        params.put("typeName", "事假");
        params.put("className", "软件1班");
        params.put("requestId", 9L);
        params.put("classId", 1L);
        params.put("majorId", 2L);
        params.put("leaveTypeName", "事假");
        params.put("status", "APPROVED");
        params.put("collegeIds", List.of(3L));
        params.put("from", LocalDateTime.of(2026, 12, 1, 0, 0));
        params.put("to", LocalDateTime.of(2027, 1, 1, 0, 0));
        for (String name : List.of("Overdue", "Pending")) {
            String rows = sql(config, ReturnRecordMapper.class, "selectCheckIn" + name, params);
            String count = sql(config, ReturnRecordMapper.class, "countCheckIn" + name, params);
            assertEquals(rows.substring(rows.indexOf("WHERE"), rows.indexOf("ORDER BY")).trim(),
                    count.substring(count.indexOf("WHERE")).trim());
            assertTrue(rows.contains("AND req.id = ?"));
        }
        String rows = sql(config, HandledMapper.class, "selectPage", params);
        String count = sql(config, HandledMapper.class, "count", params);
        assertTrue(rows.contains("t.actedAt < ?"));
        assertEquals(rows.substring(rows.lastIndexOf("WHERE"), rows.indexOf("ORDER BY")).trim(),
                count.substring(count.lastIndexOf("WHERE")).trim());
        Class<?> stats = com.leave.approval.mapper.StatsMapper.class;
        for (String name : List.of("summary", "exportRows")) {
            String statement = sql(config, stats, name, params);
            for (String condition : List.of("v.college_id_snapshot IN", "v.class_id_snapshot = ?", "c.major_id = ?",
                    "v.leave_type_name_snapshot = ?", "r.status = ?", "r.created_at < ?")) {
                assertTrue(statement.contains(condition), statement);
            }
        }
    }

    private String sql(MybatisConfiguration config, Class<?> mapper, String name, Map<String, Object> params) {
        return config.getMappedStatement(mapper.getName() + "." + name).getBoundSql(params).getSql().replaceAll("\\s+", " ").trim();
    }

    @Test
    void routePreviewUsesExactTwentyFourHourBoundary() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 10, 16, 30);
        assertEquals(0.5, service.previewRoute(start, start.plusHours(24).minusSeconds(1), 1L).get("days"));
        assertEquals(2.0, service.previewRoute(start, start.plusHours(24), 1L).get("days"));
        assertEquals(3.0, service.previewRoute(start, start.plusHours(32), 1L).get("days"));
        assertThrows(BusinessException.class, () -> service.previewRoute(start, start, 1L));
    }

    /**
     * MyBatis-Plus 的 Lambda 条件构造器依赖实体元数据缓存，正常由 Spring 启动阶段初始化。
     * 纯单元测试没有容器，需要显式注册本测试用到的实体，否则构造 wrapper 会抛“找不到 lambda 缓存”。
     */
    @org.junit.jupiter.api.BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, LeaveRequest.class);
        TableInfoHelper.initTableInfo(assistant, ApprovalStep.class);
        TableInfoHelper.initTableInfo(assistant, ReturnRecord.class);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        requestMapper = mock(LeaveRequestMapper.class);
        revisionMapper = mock(LeaveRequestRevisionMapper.class);
        stepMapper = mock(ApprovalStepMapper.class);
        ruleMapper = mock(ApprovalRuleMapper.class);
        courseMapper = mock(com.leave.approval.mapper.CourseMapper.class);
        studentCourseMapper = mock(com.leave.approval.mapper.StudentCourseMapper.class);
        sectionMapper = mock(com.leave.approval.mapper.AcademicSectionMapper.class);
        when(studentCourseMapper.selectList(any())).thenReturn(java.util.List.of());
        when(sectionMapper.selectList(any())).thenReturn(java.util.List.of());
        typeMapper = mock(LeaveTypeMapper.class);
        userMapper = mock(SysUserMapper.class);
        roleMapper = mock(SysRoleMapper.class);
        recordMapper = mock(ReturnRecordMapper.class);
        eventMapper = mock(ReturnRecordEventMapper.class);
        orgClassMapper = mock(OrgClassMapper.class);
        orgCollegeMapper = mock(OrgCollegeMapper.class);
        auditLogMapper = mock(AuditLogMapper.class);
        scopeService = mock(DataScopeService.class);

        ObjectProvider<ReasonCipherService> cipherProvider = mock(ObjectProvider.class);
        cipher = new ReasonCipherService(DEMO_KEY);
        when(cipherProvider.getIfAvailable()).thenReturn(cipher);

        Clock clock = Clock.fixed(Instant.parse("2026-12-09T02:00:00Z"), ZONE);
        service = new LeaveService(requestMapper, revisionMapper, stepMapper, ruleMapper, courseMapper, studentCourseMapper, sectionMapper,
                new com.leave.approval.config.TermCalendar("2026-09-07"), typeMapper,
                userMapper, roleMapper, recordMapper, eventMapper, orgClassMapper, orgCollegeMapper,
                auditLogMapper, scopeService, cipherProvider, new com.leave.approval.security.ReasonSimilarityService(),
                mock(AttachmentService.class),
                mock(NotificationService.class), mock(HandledMapper.class), new ObjectMapper(), clock);

        student = user(1L, "student1", "STUDENT", 1L);
        counselor = user(2L, "teacher1", "COUNSELOR", 1L);
        when(userMapper.selectById(1L)).thenReturn(student);
        when(userMapper.selectById(2L)).thenReturn(counselor);
        when(scopeService.enrich(any())).thenAnswer(inv -> inv.getArgument(0));

        LeaveType type = new LeaveType();
        type.setId(2L);
        type.setCode("PERSONAL");
        type.setName("事假");
        type.setEnabled(1);
        when(typeMapper.selectById(2L)).thenReturn(type);

        OrgClass org = new OrgClass();
        org.setId(1L);
        org.setCollegeId(1L);
        org.setName("软件工程2401班");
        when(orgClassMapper.selectById(1L)).thenReturn(org);

        OrgCollege college = new OrgCollege();
        college.setId(1L);
        college.setName("信息工程学院");
        when(orgCollegeMapper.selectById(1L)).thenReturn(college);

        when(roleMapper.selectById(2L)).thenReturn(role(2L, "COUNSELOR"));
        when(roleMapper.selectById(3L)).thenReturn(role(3L, "COLLEGE_LEADER"));
        when(roleMapper.selectById(4L)).thenReturn(role(4L, "DEAN"));
        when(roleMapper.selectById(5L)).thenReturn(role(5L, "PARTY_COMMITTEE"));

        when(requestMapper.insert(any(LeaveRequest.class))).thenAnswer(inv -> {
            inv.getArgument(0, LeaveRequest.class).setId(100L);
            return 1;
        });
        when(revisionMapper.insert(any(LeaveRequestRevision.class))).thenAnswer(inv -> {
            inv.getArgument(0, LeaveRequestRevision.class).setId(200L);
            return 1;
        });
        when(stepMapper.insert(any(ApprovalStep.class))).thenReturn(1);
    }

    private SysUser user(Long id, String name, String roleCode, Long classId) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(name);
        u.setRealName(name);
        u.setEnabled(1);
        u.setRoleCode(roleCode);
        u.setClassId(classId);
        u.setCollegeId(1L);
        return u;
    }

    private SysRole role(Long id, String code) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setRoleCode(code);
        r.setEnabled(1);
        return r;
    }

    private ApprovalRule rule(Long id, int min, int minIncl, Integer max, int maxIncl, Long roleId, String kind) {
        ApprovalRule r = new ApprovalRule();
        r.setId(id);
        r.setRuleSetVersion(1);
        r.setMinDays(min);
        r.setMinInclusive(minIncl);
        r.setMaxDays(max);
        r.setMaxInclusive(maxIncl);
        r.setRouteKind(kind);
        r.setApproverRoleId(roleId);
        r.setTargetProcessCode("SUSPENSION_REFERRAL".equals(kind) ? "SUSPENSION_PROCESS" : null);
        r.setVisibleReason(1);
        r.setVisibleAttachment(0);
        r.setEnabled(1);
        r.setEffectiveFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        return r;
    }

    /** 学校已确认的分级区间：≤3 / 3-7 / 7-14 / 14-42 / >42 转休学。 */
    private void stubRules() {
        when(ruleMapper.selectList(any())).thenReturn(List.of(
                rule(1L, 0, 1, 3, 1, 2L, "APPROVAL"),
                rule(2L, 3, 0, 7, 1, 3L, "APPROVAL"),
                rule(3L, 7, 0, 14, 1, 4L, "APPROVAL"),
                rule(4L, 14, 0, 42, 1, 5L, "APPROVAL"),
                rule(5L, 42, 0, null, 0, null, "SUSPENSION_REFERRAL")));
    }

    private LeaveRequestDto dto(String start, String end) {
        LeaveRequestDto d = new LeaveRequestDto();
        d.setLeaveTypeId(2L);
        d.setStartTime(LocalDateTime.parse(start));
        d.setEndTime(LocalDateTime.parse(end));
        d.setOffCampus("NO");
        d.setReason("测试原因");
        d.setPeriodCount(0);
        return d;
    }

    /** 保留旧的起止参数语义：测试用天数直接作为路由时长传入。 */
    private LeaveRequestDto dtoByDays(String start, String end) {
        LeaveRequestDto d = dto(start, end);
        return d;
    }

    private LoginUser login(long id) {
        return new LoginUser(id, "u" + id, "ROLE");
    }

    private java.util.List<ApprovalStep> capturedSteps() {
        ArgumentCaptor<ApprovalStep> captor = ArgumentCaptor.forClass(ApprovalStep.class);
        verify(stepMapper, atLeastOnce()).insert(captor.capture());
        return captor.getAllValues();
    }

    private java.util.List<String> capturedRoles() {
        return capturedSteps().stream().map(ApprovalStep::getApproverRoleCodeSnapshot).toList();
    }

    // ---------------- 分级审批路由 ----------------

    @Test
    @DisplayName("R-01 1 天 → 仅辅导员一级")
    void routeOneDayToCounselor() {
        stubRules();
        service.submit(login(1L), dto("2026-12-15T09:00:00", "2026-12-15T18:00:00"));
        assertEquals(List.of("COUNSELOR"), capturedRoles());
    }

    @Test
    @DisplayName("R-02 3 天 → 仅辅导员一级")
    void routeThreeDaysToCounselor() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-17T18:00:00"));
        assertEquals(List.of("COUNSELOR"), capturedRoles());
    }

    @Test
    @DisplayName("R-03 4 天 → 辅导员 → 学院分管领导")
    void routeFourDaysTwoTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-18T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER"), capturedRoles());
    }

    @Test
    @DisplayName("R-04 7 天 → 辅导员 → 学院分管领导")
    void routeSevenDaysTwoTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-21T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER"), capturedRoles());
    }

    @Test
    @DisplayName("R-05 8 天 → 辅导员 → 学院分管领导 → 院长")
    void routeEightDaysThreeTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-22T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN"), capturedRoles());
    }

    @Test
    @DisplayName("R-06 14 天 → 三级，末级为院长")
    void routeFourteenDaysThreeTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-28T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN"), capturedRoles());
    }

    @Test
    @DisplayName("R-07 15 天 → 四级，末级为党政联席会")
    void routeFifteenDaysFourTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2026-12-29T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE"), capturedRoles());
    }

    @Test
    @DisplayName("R-08 42 天 → 四级，末级为党政联席会")
    void routeFortyTwoDaysFourTiers() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2027-01-25T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE"), capturedRoles());
    }

    @Test
    @DisplayName("R-09 43 天 → 仍走完四级，末级通过后转休学")
    void routeFortyThreeDaysStillRunsFullChain() {
        stubRules();
        service.submit(login(1L), dtoByDays("2026-12-15T09:00:00", "2027-01-26T18:00:00"));
        List<ApprovalStep> steps = capturedSteps();
        assertEquals(4, steps.size());
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE"), capturedRoles());
        // 节点序号必须从 1 连续递增，保证逐级推进
        for (int i = 0; i < steps.size(); i++) {
            assertEquals(i + 1, steps.get(i).getStepNo());
        }
    }

    @Test
    @DisplayName("R-10 无匹配规则时拒绝提交")
    void rejectsWhenNoRuleMatches() {
        when(ruleMapper.selectList(any())).thenReturn(List.of());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submit(login(1L), dto("2026-12-15T09:00:00", "2026-12-15T18:00:00")));
        assertTrue(ex.getMessage().contains("审批规则"));
    }
    @Test
    @DisplayName("R-11 末级判定：还有下一级时保持审批中")
    void keepsPendingWhenNextTierExists() {
        stubRules();
        assertEquals("PENDING", service.nextStatusAfterApprove(10.0, 2L, true));
    }

    @Test
    @DisplayName("R-12 末级判定：42 天以内走完即通过")
    void approvesWhenChainFinished() {
        stubRules();
        assertEquals("APPROVED", service.nextStatusAfterApprove(42.0, 2L, false));
    }

    @Test
    @DisplayName("R-13 末级判定：超过 42 天走完转教务处线下办理")
    void refersWhenChainFinishedOverLimit() {
        stubRules();
        assertEquals("REFERRED", service.nextStatusAfterApprove(43.0, 2L, false));
    }

    @Test
    @DisplayName("R-13b 42 天是服务层硬约束：规则表删掉转介规则后，43 天仍不得批成已批准")
    void refersOverLimitEvenWithoutReferralRule() {
        // 只留四级 APPROVAL，故意去掉 SUSPENSION_REFERRAL —— 模拟管理员误删/停用规则
        when(ruleMapper.selectList(any())).thenReturn(List.of(
                rule(1L, 0, 1, 3, 1, 2L, "APPROVAL"),
                rule(2L, 3, 0, 7, 1, 3L, "APPROVAL"),
                rule(3L, 7, 0, 14, 1, 4L, "APPROVAL"),
                rule(4L, 14, 0, 42, 1, 5L, "APPROVAL")));
        assertEquals("REFERRED", service.nextStatusAfterApprove(43.0, 2L, false));
        // 边界：正好 42 天仍正常通过
        assertEquals("APPROVED", service.nextStatusAfterApprove(42.0, 2L, false));
    }
    // ---------------- 退回后重新提交 ----------------

    private LeaveRequest returnedRequest() {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        req.setRequestNo("LV-TEST-100");
        req.setStudentId(1L);
        req.setStatus("RETURNED");
        req.setCurrentRevisionNo(1);
        req.setCurrentRoundNo(1);
        req.setCurrentStepNo(1);
        when(requestMapper.selectById(100L)).thenReturn(req);
        return req;
    }

    @Test
    @DisplayName("RS-01 重新提交生成新版本与新轮次，并从第 1 级重审")
    void resubmitCreatesNewRevisionAndRound() {
        stubRules();
        returnedRequest();
        when(requestMapper.update(any(), any())).thenReturn(1);

        service.resubmit(login(1L), 100L, dtoByDays("2026-12-15T09:00:00", "2026-12-18T18:00:00"));

        ArgumentCaptor<LeaveRequestRevision> revCaptor = ArgumentCaptor.forClass(LeaveRequestRevision.class);
        verify(revisionMapper).insert(revCaptor.capture());
        assertEquals(2, revCaptor.getValue().getRevisionNo(), "新版本号应为 2");

        List<ApprovalStep> steps = capturedSteps();
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER"), capturedRoles());
        for (ApprovalStep step : steps) {
            assertEquals(2, step.getRoundNo(), "新节点应属于第 2 轮");
        }
        assertEquals(1, steps.get(0).getStepNo());
        verify(requestMapper).update(any(), any());
    }

    @Test
    @DisplayName("RS-02 非本人不能重新提交")
    void resubmitRejectsNonOwner() {
        stubRules();
        returnedRequest();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resubmit(login(2L), 100L, dto("2026-12-15T09:00:00", "2026-12-15T18:00:00")));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("RS-03 只有退回补充状态可以重新提交")
    void resubmitRejectsOtherStatus() {
        stubRules();
        LeaveRequest req = returnedRequest();
        req.setStatus("PENDING");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resubmit(login(1L), 100L, dto("2026-12-15T09:00:00", "2026-12-15T18:00:00")));
        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("RS-04 重新提交时内容变化会影响新的审批链")
    void resubmitRecomputesChain() {
        stubRules();
        returnedRequest();
        when(requestMapper.update(any(), any())).thenReturn(1);
        service.resubmit(login(1L), 100L, dtoByDays("2026-12-15T09:00:00", "2026-12-22T18:00:00"));
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER", "DEAN"), capturedRoles());
    }

    // ---------------- 退回并指定节点 ----------------

    private ApprovalStep pendingStepOf(long requestId, int roundNo, int stepNo) {
        ApprovalStep s = new ApprovalStep();
        s.setRequestId(requestId);
        s.setRoundNo(roundNo);
        s.setStepNo(stepNo);
        return s;
    }

    @Test
    @DisplayName("RT-01 无退回指令或指令为 0 → 从第 1 级全链重审")
    void restartDefaultsToFirstLevel() {
        LeaveRequest req = new LeaveRequest();
        req.setReturnTargetLevel(null);
        assertEquals(1, service.resolveRestartLevel(req, 3));
        req.setReturnTargetLevel(0);
        assertEquals(1, service.resolveRestartLevel(req, 3));
    }

    @Test
    @DisplayName("RT-02 指令为第 N 级且审批链覆盖该级 → 从第 N 级重审")
    void restartAtTargetLevel() {
        LeaveRequest req = new LeaveRequest();
        req.setReturnTargetLevel(2);
        assertEquals(2, service.resolveRestartLevel(req, 3));
        req.setReturnTargetLevel(3);
        assertEquals(3, service.resolveRestartLevel(req, 3));
    }

    @Test
    @DisplayName("RT-03 学生修改后审批链变短、目标超出链长 → 降级为全链重审")
    void restartDowngradesWhenTargetExceedsChain() {
        LeaveRequest req = new LeaveRequest();
        req.setReturnTargetLevel(5);
        assertEquals(1, service.resolveRestartLevel(req, 3), "目标超出链长应降级为 1，不得越界建节点");
    }

    @Test
    @DisplayName("RT-04 退回目标不能是当前或更后的层级")
    void rejectsTargetAtOrAfterCurrentStep() {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        ApprovalStep current = pendingStepOf(100L, 1, 2);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validateReturnTarget(req, current, 2));
        assertEquals(400, ex.getCode());
        ex = assertThrows(BusinessException.class,
                () -> service.validateReturnTarget(req, current, 3));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("RT-05 退回目标必须在本轮已审批通过，未到达的层级不可作为目标")
    void rejectsTargetNotApprovedThisRound() {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        ApprovalStep current = pendingStepOf(100L, 1, 3);
        when(stepMapper.selectCount(any())).thenReturn(0L);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validateReturnTarget(req, current, 1));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("RT-06 本轮已通过的层级可作为退回目标")
    void acceptsApprovedTarget() {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        ApprovalStep current = pendingStepOf(100L, 1, 3);
        when(stepMapper.selectCount(any())).thenReturn(1L);
        assertEquals(1, service.validateReturnTarget(req, current, 1));
        assertEquals(2, service.validateReturnTarget(req, current, 2));
    }

    @Test
    @DisplayName("RS-05 退回指定第 2 级：重提后第 1 级沿用，从第 2 级重审")
    void resubmitReusesLevelsBeforeTarget() {
        stubRules();
        LeaveRequest req = returnedRequest();
        req.setReturnTargetLevel(2);
        when(requestMapper.update(any(), any())).thenReturn(1);

        service.resubmit(login(1L), 100L, dtoByDays("2026-12-15T09:00:00", "2026-12-18T18:00:00"));

        List<ApprovalStep> steps = capturedSteps();
        assertEquals(List.of("COUNSELOR", "COLLEGE_LEADER"), capturedRoles(), "沿用层级也要建节点，保证轮次审计链完整");
        assertEquals(1, steps.get(0).getStepNo());
        assertEquals("AUTO_PASS", steps.get(0).getAction(), "第 1 级应标记为沿用，不得留空成待办");
        assertEquals("上一轮第 1 级已审批通过，本轮沿用", steps.get(0).getComment());
        assertNull(steps.get(1).getAction(), "第 2 级应重新待办");
    }

    @Test
    @DisplayName("RS-06 无退回指令的重提不产生沿用节点")
    void resubmitWithoutTargetRebuildsFullChain() {
        stubRules();
        returnedRequest();
        when(requestMapper.update(any(), any())).thenReturn(1);

        service.resubmit(login(1L), 100L, dtoByDays("2026-12-15T09:00:00", "2026-12-18T18:00:00"));

        for (ApprovalStep step : capturedSteps()) {
            assertNull(step.getAction(), "全链重审时每个节点都应是待办");
        }
    }

    @Test
    @DisplayName("RS-07 修改后链变短：原退回目标降级为全链重审")
    void resubmitDowngradesWhenChainShortened() {
        stubRules();
        LeaveRequest req = returnedRequest();
        req.setReturnTargetLevel(3);
        when(requestMapper.update(any(), any())).thenReturn(1);

        service.resubmit(login(1L), 100L, dtoByDays("2026-12-15T09:00:00", "2026-12-16T18:00:00"));

        assertEquals(List.of("COUNSELOR"), capturedRoles(), "2 天审批链只有一级");
        for (ApprovalStep step : capturedSteps()) {
            assertNull(step.getAction(), "降级后应全链重审，不应有沿用节点");
        }
    }
    // ---------------- 提交校验 ----------------

    @Test
    @DisplayName("S-01 未选择有效时段被拒绝")
    void rejectsInvalidSlot() {
        stubRules();
        LeaveRequestDto d = dto("2026-12-15T18:00:00", "2026-12-15T09:00:00");
        assertThrows(BusinessException.class,
                () -> service.submit(login(1L), d));
    }

    @Test
    @DisplayName("SLOT-01 单日上午时段：记录班次并走最低档审批")
    void submitsMorningHalfDay() {
        stubRules();
        LeaveRequestDto d = dto("2026-12-15T08:20:00", "2026-12-15T12:00:00");
        d.setPeriodSlot("MORNING");
        service.submit(login(1L), d);
        ArgumentCaptor<LeaveRequestRevision> captor = ArgumentCaptor.forClass(LeaveRequestRevision.class);
        verify(revisionMapper).insert(captor.capture());
        assertEquals("MORNING", captor.getValue().getPeriodSlot());
        assertEquals(List.of("COUNSELOR"), capturedRoles());
    }

    @Test
    @DisplayName("SLOT-02 时段请假跨天被拒绝")
    void rejectsSlotAcrossDays() {
        stubRules();
        LeaveRequestDto d = dto("2026-12-15T08:20:00", "2026-12-16T12:00:00");
        d.setPeriodSlot("MORNING");
        assertThrows(BusinessException.class,
                () -> service.submit(login(1L), d));
    }

    @Test
    @DisplayName("S-02 非学生不能提交")
    void rejectsNonStudentSubmit() {
        stubRules();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submit(login(2L), dto("2026-12-15T09:00:00", "2026-12-15T18:00:00")));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("S-03 续假必须挂在本人已批准的申请上")
    void rejectsContinuationOfOthersRequest() {
        stubRules();
        LeaveRequest parent = new LeaveRequest();
        parent.setId(9L);
        parent.setStudentId(2L);
        parent.setStatus("APPROVED");
        when(requestMapper.selectById(9L)).thenReturn(parent);
        LeaveRequestDto d = dto("2026-12-15T09:00:00", "2026-12-15T18:00:00");
        d.setParentId(9L);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(login(1L), d));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("S-04 未配置班级范围时拒绝提交")
    void rejectsWhenStudentHasNoClassScope() {
        stubRules();
        student.setClassId(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submit(login(1L), dto("2026-12-15T09:00:00", "2026-12-15T18:00:00")));
        assertEquals(400, ex.getCode());
    }

    // ---------------- 审批授权 ----------------

    private LeaveRequest pendingRequest(long stepRoleId, String roleCode, String status) {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        req.setStudentId(1L);
        req.setStatus(status);
        req.setCurrentRoundNo(1);
        req.setCurrentStepNo(1);
        req.setCurrentRevisionNo(1);
        when(requestMapper.selectById(100L)).thenReturn(req);

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setId(200L);
        rev.setRequestId(100L);
        rev.setRevisionNo(1);
        rev.setClassIdSnapshot(1L);
        rev.setCollegeIdSnapshot(1L);
        rev.setStartTime(LocalDateTime.of(2026, 12, 1, 9, 0));
        when(revisionMapper.selectOne(any())).thenReturn(rev);

        ApprovalStep step = new ApprovalStep();
        step.setId(300L);
        step.setRequestId(100L);
        step.setRoundNo(1);
        step.setStepNo(1);
        step.setApproverRoleId(stepRoleId);
        step.setApproverRoleCodeSnapshot(roleCode);
        step.setVisibleReason(1);
        step.setVisibleAttachment(0);
        when(stepMapper.selectOne(any())).thenReturn(step);
        return req;
    }

    private ApprovalDto approval(String action) {
        ApprovalDto d = new ApprovalDto();
        d.setAction(action);
        d.setComment("意见");
        return d;
    }

    @Test
    @DisplayName("A-01 数据范围不匹配时拒绝审批")
    void rejectsApproverOutsideScope() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(false);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(login(2L), 100L, approval("APPROVE")));
        assertEquals(403, ex.getCode());
        verify(stepMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("A-02 通过后申请进入 APPROVED")
    void approvesAndClosesRequest() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        when(stepMapper.update(any(), any())).thenReturn(1);
        when(requestMapper.update(any(), any())).thenReturn(1);
        service.approve(login(2L), 100L, approval("APPROVE"));
        verify(requestMapper).update(any(), any());
    }

    @Test
    @DisplayName("A-03 节点已被并发处理时返回 409")
    void rejectsConcurrentApproval() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        when(stepMapper.update(any(), any())).thenReturn(0);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(login(2L), 100L, approval("APPROVE")));
        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("A-04 非审批中状态不可审批")
    void rejectsApproveOnClosedRequest() {
        pendingRequest(2L, "COUNSELOR", "APPROVED");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(login(2L), 100L, approval("APPROVE")));
        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("A-05 非法动作被拒绝")
    void rejectsIllegalAction() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(login(2L), 100L, approval("DELETE")));
        assertEquals(400, ex.getCode());
    }

    // ---------------- 销假与归档 ----------------

    @Test
    @DisplayName("C-01 非本班辅导员不能核验销假")
    void rejectsVerifyByOtherCounselor() {
        pendingRequest(2L, "COUNSELOR", "APPROVED");
        ReturnRecord record = new ReturnRecord();
        record.setId(500L);
        record.setRequestId(100L);
        record.setStatus("WAITING_COUNSELOR");
        record.setStudentConfirmedBy(1L);
        record.setStudentConfirmedAt(LocalDateTime.of(2026, 12, 3, 10, 0));
        record.setVersion(0L);
        when(recordMapper.selectOne(any())).thenReturn(record);
        when(scopeService.isCounselorOf(2L, 1L)).thenReturn(false);

        VerifyReturnDto d = new VerifyReturnDto();
        d.setResult("RETURNED");
        d.setVerifiedReturnTime(LocalDateTime.of(2026, 12, 3, 10, 0));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.verifyReturn(login(2L), 100L, d));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("C-02 未来返校时间被拒绝")
    void rejectsFutureReturnTime() {
        pendingRequest(2L, "COUNSELOR", "APPROVED");
        CheckInDto d = new CheckInDto();
        d.setActualReturnTime(LocalDateTime.of(2027, 1, 1, 10, 0));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmReturn(login(1L), 100L, d));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("C-03 重复销假被拒绝")
    void rejectsDuplicateCheckIn() {
        pendingRequest(2L, "COUNSELOR", "APPROVED");
        ReturnRecord existing = new ReturnRecord();
        existing.setId(500L);
        when(recordMapper.selectOne(any())).thenReturn(existing);
        CheckInDto d = new CheckInDto();
        d.setActualReturnTime(LocalDateTime.of(2026, 12, 3, 10, 0));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.confirmReturn(login(1L), 100L, d));
        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("C-04 非管理员不能归档")
    void rejectsArchiveByNonAdmin() {
        pendingRequest(2L, "COUNSELOR", "COMPLETED");
        when(scopeService.hasRole(2L, "ADMIN")).thenReturn(false);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.archive(login(2L), 100L));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("C-05 非本人不能撤销")
    void rejectsRevokeByOthers() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.revoke(login(2L), 100L));
        assertEquals(403, ex.getCode());
    }

    // ---------------- 不离校单自动办结 ----------------

    private LeaveRequest noOffCampusRequest(String status, String offCampus) {
        LeaveRequest req = new LeaveRequest();
        req.setId(100L);
        req.setRequestNo("LV-TEST-100");
        req.setStudentId(1L);
        req.setStatus(status);
        req.setCurrentRevisionNo(1);
        when(requestMapper.selectById(100L)).thenReturn(req);

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setId(200L);
        rev.setRequestId(100L);
        rev.setRevisionNo(1);
        rev.setOffCampus(offCampus);
        when(revisionMapper.selectOne(any())).thenReturn(rev);
        return req;
    }

    @Test
    @DisplayName("AF-01 不离校申请结束后由系统自动办结为 COMPLETED")
    void autoFinishNoOffCampusRequest() {
        noOffCampusRequest("ON_LEAVE", "NO");
        when(requestMapper.selectAutoFinishable(any(LocalDateTime.class), anyInt())).thenReturn(List.of(100L));
        when(requestMapper.update(any(), any())).thenReturn(1);

        int finished = service.autoFinishNoOffCampus(500);

        assertEquals(1, finished);
        verify(requestMapper).update(any(), any());
        verify(auditLogMapper, atLeastOnce()).insert(any(AuditLog.class));
    }

    @Test
    @DisplayName("AF-02 离校申请不被自动办结（二次校验防御）")
    void doesNotAutoFinishOffCampusRequest() {
        noOffCampusRequest("ON_LEAVE", "YES");
        when(requestMapper.selectAutoFinishable(any(LocalDateTime.class), anyInt())).thenReturn(List.of(100L));

        int finished = service.autoFinishNoOffCampus(500);

        assertEquals(0, finished);
        verify(requestMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("V-01 学生本人可见本人原因")
    void ownerSeesReason() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        Map<String, Object> detail = service.detail(login(1L), 100L);
        assertEquals(100L, detail.get("id"));
    }

    // ---------------- 本人列表：销假进度 ----------------

    @Test
    @DisplayName("M-01 本人列表带出销假状态，避免把已确认返校的单子继续当待销假")
    void myRequestsCarriesCheckInStatus() {
        LeaveRequest req = pendingRequest(2L, "COUNSELOR", "ON_LEAVE");
        when(requestMapper.selectList(any())).thenReturn(List.of(req));

        ReturnRecord record = new ReturnRecord();
        record.setId(500L);
        record.setRequestId(100L);
        record.setStatus("WAITING_COUNSELOR");
        record.setStudentConfirmedBy(1L);
        record.setStudentConfirmedAt(LocalDateTime.of(2026, 12, 3, 10, 0));
        when(recordMapper.selectList(any())).thenReturn(List.of(record));

        List<Map<String, Object>> views = service.myRequests(login(1L), 1, 20).get("items") instanceof List<?> v
                ? (List<Map<String, Object>>) v : List.of();

        assertEquals(1, views.size());
        // 申请状态仍是休假中，销假进度必须单独带出，前端才能区分“待销假”和“待核验”
        assertEquals("ON_LEAVE", views.get(0).get("status"));
        assertEquals("WAITING_COUNSELOR", views.get(0).get("checkInStatus"));
        assertNotNull(views.get(0).get("studentConfirmedAt"));
    }

    @Test
    @DisplayName("M-02 未发起销假时 checkInStatus 为 null")
    void myRequestsWithoutCheckInIsNull() {
        LeaveRequest req = pendingRequest(2L, "COUNSELOR", "ON_LEAVE");
        when(requestMapper.selectList(any())).thenReturn(List.of(req));
        when(recordMapper.selectList(any())).thenReturn(List.of());

        List<Map<String, Object>> views = service.myRequests(login(1L), 1, 20).get("items") instanceof List<?> v
                ? (List<Map<String, Object>>) v : List.of();

        assertEquals(1, views.size());
        assertNull(views.get(0).get("checkInStatus"));
    }

    // ---------------- 本轮新增的业务规则 ----------------

    @Test
    @DisplayName("FIX-01 本人已有生效申请时，重叠时段重复提交被拒绝")
    void submitRejectsOverlappingActiveRequest() {
        stubRules();
        LeaveRequest existing = new LeaveRequest();
        existing.setId(9L);
        existing.setRequestNo("LV-EXIST");
        existing.setStudentId(1L);
        existing.setStatus("APPROVED");
        existing.setCurrentRevisionNo(1);
        when(requestMapper.selectList(any())).thenReturn(List.of(existing));
        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setRequestId(9L);
        rev.setRevisionNo(1);
        rev.setStartTime(LocalDateTime.parse("2026-12-15T09:00:00"));
        rev.setEndTime(LocalDateTime.parse("2026-12-17T18:00:00"));
        when(revisionMapper.selectOne(any())).thenReturn(rev);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submit(login(1L), dto("2026-12-16T09:00:00", "2026-12-18T18:00:00")));
        assertEquals(409, ex.getCode());
        assertTrue(ex.getMessage().contains("重叠"));
    }

    @Test
    @DisplayName("FIX-02 请假区间已结束的申请不能再批准")
    void approveRejectsExpiredRequest() {
        LeaveRequest req = new LeaveRequest();
        req.setId(1L);
        req.setRequestNo("LV-EXPIRED");
        req.setStudentId(1L);
        req.setStatus("PENDING");
        req.setCurrentRevisionNo(1);
        req.setCurrentRoundNo(1);
        req.setCurrentStepNo(1);
        when(requestMapper.selectById(1L)).thenReturn(req);

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setRequestId(1L);
        rev.setRevisionNo(1);
        rev.setStartTime(LocalDateTime.parse("2026-12-01T09:00:00"));
        rev.setEndTime(LocalDateTime.parse("2026-12-07T18:00:00"));
        when(revisionMapper.selectOne(any())).thenReturn(rev);

        ApprovalStep step = new ApprovalStep();
        step.setId(5L);
        step.setRequestId(1L);
        step.setRoundNo(1);
        step.setStepNo(1);
        step.setApproverRoleCodeSnapshot("COUNSELOR");
        when(stepMapper.selectOne(any())).thenReturn(step);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);

        ApprovalDto action = new ApprovalDto();
        action.setAction("APPROVE");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(login(2L), 1L, action));
        assertEquals(409, ex.getCode());
        assertTrue(ex.getMessage().contains("已结束"));
    }

    @Test
    @DisplayName("FIX-03 撤销后本轮未处理节点被标记为 CANCELLED")
    void revokeCancelsRemainingSteps() {
        LeaveRequest req = new LeaveRequest();
        req.setId(1L);
        req.setRequestNo("LV-REVOKE");
        req.setStudentId(1L);
        req.setStatus("PENDING");
        req.setCurrentRevisionNo(1);
        req.setCurrentRoundNo(1);
        req.setCurrentStepNo(1);
        when(requestMapper.selectById(1L)).thenReturn(req);
        when(requestMapper.update(any(), any())).thenReturn(1);

        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setRequestId(1L);
        rev.setRevisionNo(1);
        rev.setStartTime(LocalDateTime.parse("2026-12-20T09:00:00"));
        rev.setEndTime(LocalDateTime.parse("2026-12-21T18:00:00"));
        when(revisionMapper.selectOne(any())).thenReturn(rev);

        service.revoke(login(1L), 1L);

        ArgumentCaptor<ApprovalStep> captor = ArgumentCaptor.forClass(ApprovalStep.class);
        verify(stepMapper, atLeastOnce()).update(captor.capture(), any());
        assertTrue(captor.getAllValues().stream()
                .anyMatch(s -> "CANCELLED".equals(s.getAction())));
    }

    // ---------------- 审批相似申请提示（请假原因查重） ----------------

    private static final String REASON_A = "家中祖母突发疾病住院，需要本人回家陪护三天";
    private static final String REASON_A_PARAPHRASE = "家中祖母突发疾病住院，需要本人回家陪护3天";
    private static final String REASON_B = "参加全国大学生程序设计竞赛，需要到外地参赛";

    /** 构造当前申请的版本：带（或不带）可解密的原因密文，其余字段与 pendingRequest 对齐。 */
    private LeaveRequestRevision revisionWithReason(String reason) {
        LeaveRequestRevision rev = new LeaveRequestRevision();
        rev.setId(200L);
        rev.setRequestId(100L);
        rev.setRevisionNo(1);
        rev.setClassIdSnapshot(1L);
        rev.setCollegeIdSnapshot(1L);
        rev.setStartTime(LocalDateTime.of(2026, 12, 1, 9, 0));
        rev.setEndTime(LocalDateTime.of(2026, 12, 2, 18, 0));
        if (reason != null) {
            ReasonCipherService.Ciphertext ct =
                    cipher.encrypt(reason.getBytes(java.nio.charset.StandardCharsets.UTF_8), 100L, 1);
            rev.setReasonCiphertext(ct.data());
            rev.setReasonNonce(ct.nonce());
            rev.setReasonKeyVersion("DEMO_AES_256_GCM_V1");
        }
        when(revisionMapper.selectOne(any())).thenReturn(rev);
        return rev;
    }

    /** 构造候选比对行（Mapper 返回的 Map）：密文按该行的 requestId/revisionNo 绑定 AAD。 */
    private Map<String, Object> candidateRow(long requestId, String text, boolean broken) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("requestId", requestId);
        row.put("requestNo", "LV-" + requestId);
        row.put("status", "COMPLETED");
        row.put("createdAt", LocalDateTime.of(2026, 11, 1, 9, 0));
        row.put("revisionNo", 1);
        row.put("typeName", "事假");
        row.put("startTime", LocalDateTime.of(2026, 11, 2, 9, 0));
        row.put("endTime", LocalDateTime.of(2026, 11, 3, 18, 0));
        if (broken) {
            row.put("reasonCiphertext", "broken".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            row.put("reasonNonce", new byte[12]);
        } else {
            ReasonCipherService.Ciphertext ct =
                    cipher.encrypt(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), requestId, 1);
            row.put("reasonCiphertext", ct.data());
            row.put("reasonNonce", ct.nonce());
        }
        row.put("reasonKeyVersion", "DEMO_AES_256_GCM_V1");
        return row;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> itemsOf(Map<String, Object> result, String key) {
        return (List<Map<String, Object>>) result.get(key);
    }

    /** 泄露断言：相似提示项绝不能携带原因明文或姓名。 */
    private void assertNoLeak(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            assertFalse(row.containsKey("reason"), "相似提示不得返回原因明文");
            assertFalse(row.containsKey("studentName"), "相似提示不得返回姓名");
        }
    }

    private void stubSimilarCandidates(List<Map<String, Object>> own, List<Map<String, Object>> cls) {
        when(requestMapper.selectOwnRecentReasons(anyLong(), anyLong(), any(LocalDateTime.class), anyInt()))
                .thenReturn(own);
        when(requestMapper.selectClassRecentReasons(anyLong(), anyLong(), anyLong(), any(LocalDateTime.class), anyInt()))
                .thenReturn(cls);
    }

    @Test
    @DisplayName("SL-01 非当前节点处理人被拒绝并写 DENIED 审计")
    void similarRejectsNonHandler() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.similarRequests(login(2L), 100L));

        assertEquals(403, ex.getCode());
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogMapper, atLeastOnce()).insert(captor.capture());
        assertEquals("REASON_SIMILAR_VIEW", captor.getValue().getActionCode());
        assertEquals("DENIED", captor.getValue().getResult());
    }

    @Test
    @DisplayName("SL-02 无开放节点（不在审批中）同样被拒绝")
    void similarRejectsWithoutOpenStep() {
        pendingRequest(2L, "COUNSELOR", "COMPLETED");
        revisionWithReason(REASON_A);
        when(stepMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.similarRequests(login(2L), 100L));

        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("SL-03 本人高度重复原因被检出，且返回项不含明文")
    void similarDetectsOwnRepeat() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(candidateRow(90L, REASON_A, false), candidateRow(91L, REASON_B, false)),
                List.of());

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(1, result.get("ownCount"));
        assertEquals(0, result.get("classCount"));
        List<Map<String, Object>> own = itemsOf(result, "ownItems");
        assertEquals(1, own.size());
        assertEquals(90L, own.get(0).get("requestId"));
        assertEquals("OWN", own.get(0).get("scope"));
        assertEquals(1.0, ((Number) own.get(0).get("similarity")).doubleValue());
        assertNoLeak(own);
    }

    @Test
    @DisplayName("SL-04 同班同学相似申请被检出且不含姓名（脱敏元信息）")
    void similarDetectsClassPeer() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(), List.of(candidateRow(95L, REASON_A, false)));

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(0, result.get("ownCount"));
        assertEquals(1, result.get("classCount"));
        List<Map<String, Object>> cls = itemsOf(result, "classItems");
        assertEquals(1, cls.size());
        assertEquals("CLASS", cls.get(0).get("scope"));
        assertNoLeak(cls);
    }

    @Test
    @DisplayName("SL-05 换两三字的变体仍被检出（换词不换意）")
    void similarDetectsParaphrase() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(candidateRow(90L, REASON_A_PARAPHRASE, false)), List.of());

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(1, result.get("ownCount"));
        double score = ((Number) itemsOf(result, "ownItems").get(0).get("similarity")).doubleValue();
        assertTrue(score >= 0.7 && score < 1.0, "变体分值应高但非全同: " + score);
    }

    @Test
    @DisplayName("SL-06 无关原因不进入提示（阈值过滤）")
    void similarFiltersUnrelated() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(candidateRow(90L, REASON_B, false)), List.of());

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(0, result.get("ownCount"));
        assertEquals(0, result.get("classCount"));
        assertTrue(itemsOf(result, "ownItems").isEmpty());
    }

    @Test
    @DisplayName("SL-07 当前申请原因缺失时返回空结果且不查候选")
    void similarHandlesMissingReason() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(null);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(0, result.get("ownCount"));
        assertEquals(0, result.get("classCount"));
        verify(requestMapper, never()).selectOwnRecentReasons(anyLong(), anyLong(), any(LocalDateTime.class), anyInt());
    }

    @Test
    @DisplayName("SL-08 候选密文损坏时跳过该条，不拖垮整个提示")
    void similarSkipsBrokenCiphertext() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(), List.of(
                candidateRow(95L, REASON_A, true), candidateRow(96L, REASON_A, false)));

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        // 损坏的那条被跳过，完好的一条照常检出
        assertEquals(1, result.get("classCount"));
        assertEquals(96L, itemsOf(result, "classItems").get(0).get("requestId"));
    }

    @Test
    @DisplayName("SL-09 超过 5 条只返回前 5 条")
    void similarCapsTopN() {
        pendingRequest(2L, "COUNSELOR", "PENDING");
        revisionWithReason(REASON_A);
        when(scopeService.canHandleStep(anyLong(), any(), any(), any(), any())).thenReturn(true);
        stubSimilarCandidates(List.of(
                candidateRow(90L, REASON_A, false), candidateRow(91L, REASON_A, false),
                candidateRow(92L, REASON_A, false), candidateRow(93L, REASON_A, false),
                candidateRow(94L, REASON_A, false), candidateRow(95L, REASON_A, false),
                candidateRow(96L, REASON_A, false)), List.of());

        Map<String, Object> result = service.similarRequests(login(2L), 100L);

        assertEquals(5, result.get("ownCount"));
        assertEquals(5, itemsOf(result, "ownItems").size());
    }

    // ---------------- 个人 vs 班级请假对比 ----------------

    /** 构造班级逐生聚合行（selectClassTermAggregates 的返回形态）。 */
    private Map<String, Object> aggRow(long studentId, long cnt, long days, long periods) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("studentId", studentId);
        row.put("cnt", cnt);
        row.put("totalDays", days);
        row.put("totalPeriods", periods);
        return row;
    }

    private void stubClassSize(long size) {
        when(requestMapper.countClassStudents(anyLong(), any(LocalDateTime.class))).thenReturn(size);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> meOf(Map<String, Object> result) {
        return (Map<String, Object>) result.get("me");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> avgOf(Map<String, Object> result) {
        return (Map<String, Object>) result.get("avg");
    }

    @Test
    @DisplayName("TC-01 同班均值只统计除本人以外有有效请假的同学（≥5 人）")
    void comparisonComputesAveragesOverPeers() {
        // 我(1L) 2 次 4 天 4 节；5 位同学各 1 次 2 天 2 节
        when(requestMapper.selectClassTermAggregates(anyLong(), any(LocalDate.class)))
                .thenReturn(List.of(aggRow(1L, 2, 4, 4), aggRow(5L, 1, 2, 2), aggRow(6L, 1, 2, 2),
                        aggRow(7L, 1, 2, 2), aggRow(8L, 1, 2, 2), aggRow(9L, 1, 2, 2)));

        Map<String, Object> result = service.myComparison(login(1L));

        assertEquals(5, result.get("peerCount"));
        assertEquals(true, result.get("comparable"));
        assertEquals(2L, meOf(result).get("count"));
        assertEquals(4L, meOf(result).get("days"));
        // 5 位同学合计 5 次 / 10 天 / 10 节，均值不把自己算进去
        assertEquals(1.0, avgOf(result).get("count"));
        assertEquals(2.0, avgOf(result).get("days"));
        assertEquals(2.0, avgOf(result).get("periods"));
        @SuppressWarnings("unchecked")
        Map<String, Object> pos = (Map<String, Object>) result.get("position");
        assertEquals("above", pos.get("count"));
        assertEquals("above", pos.get("days"));
        // 隐私口径：不再返回"高于我的占比"这类可反推分布的数据
        assertFalse(result.containsKey("moreCountPct"));
        assertFalse(result.containsKey("moreDaysPct"));
    }

    @Test
    @DisplayName("TC-02 同班有效样本少于 5 人时不出均值，返回样本不足")
    void comparisonHidesAverageWhenSampleTooSmall() {
        when(requestMapper.selectClassTermAggregates(anyLong(), any(LocalDate.class)))
                .thenReturn(List.of(aggRow(1L, 2, 4, 4), aggRow(5L, 1, 2, 2), aggRow(6L, 3, 6, 6)));

        Map<String, Object> result = service.myComparison(login(1L));

        assertEquals(2, result.get("peerCount"));
        assertEquals(false, result.get("comparable"));
        assertNull(result.get("avg"));
        assertNull(result.get("position"));
        assertTrue(String.valueOf(result.get("note")).contains("样本不足"));
    }

    @Test
    @DisplayName("TC-02b 相对位置按容忍度判定：差 0.3 次算接近，差 2 次算低于")
    void comparisonUsesToleranceForRelativePosition() {
        // 我 2 次；5 位同学各 2 次 2 天 → 完全接近
        when(requestMapper.selectClassTermAggregates(anyLong(), any(LocalDate.class)))
                .thenReturn(List.of(aggRow(1L, 2, 2, 2), aggRow(5L, 2, 2, 2), aggRow(6L, 2, 2, 2),
                        aggRow(7L, 2, 2, 2), aggRow(8L, 2, 2, 2), aggRow(9L, 2, 2, 2)));
        Map<String, Object> result = service.myComparison(login(1L));
        @SuppressWarnings("unchecked")
        Map<String, Object> pos = (Map<String, Object>) result.get("position");
        assertEquals("near", pos.get("count"));

        // 同学各 5 次 → 我 2 次低于班均 5 次（差值超过 1 个单位与 20%）
        when(requestMapper.selectClassTermAggregates(anyLong(), any(LocalDate.class)))
                .thenReturn(List.of(aggRow(1L, 2, 2, 2), aggRow(5L, 5, 5, 5), aggRow(6L, 5, 5, 5),
                        aggRow(7L, 5, 5, 5), aggRow(8L, 5, 5, 5), aggRow(9L, 5, 5, 5)));
        result = service.myComparison(login(1L));
        @SuppressWarnings("unchecked")
        Map<String, Object> pos2 = (Map<String, Object>) result.get("position");
        assertEquals("below", pos2.get("count"));
    }

    @Test
    @DisplayName("TC-03 非学生角色（无 classId 的管理员）被拒绝")
    void comparisonRejectsUserWithoutClass() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "admin1", "ADMIN", null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.myComparison(login(9L)));
        assertEquals(403, ex.getCode());
        verify(requestMapper, never()).selectClassTermAggregates(anyLong(), any(LocalDate.class));
    }

    @Test
    @DisplayName("TC-05 有带班范围的非学生（辅导员）同样被拒绝")
    void comparisonRejectsNonStudentWithClass() {
        when(userMapper.selectById(10L)).thenReturn(user(10L, "teacher2", "COUNSELOR", 1L));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.myComparison(login(10L)));
        assertEquals(403, ex.getCode());
        verify(requestMapper, never()).selectClassTermAggregates(anyLong(), any(LocalDate.class));
    }

    @Test
    @DisplayName("TC-04 班级无人请假时不出均值，提示样本不足")
    void comparisonHandlesEmptyClass() {
        when(requestMapper.selectClassTermAggregates(anyLong(), any(LocalDate.class)))
                .thenReturn(List.of());

        Map<String, Object> result = service.myComparison(login(1L));

        assertEquals(0L, meOf(result).get("count"));
        assertEquals(0, result.get("peerCount"));
        assertEquals(false, result.get("comparable"));
        assertNull(result.get("avg"));
        assertEquals(false, result.get("hasRecord"));
    }
}
