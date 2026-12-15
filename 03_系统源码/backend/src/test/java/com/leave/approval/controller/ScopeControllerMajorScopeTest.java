package com.leave.approval.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.GlobalExceptionHandler;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.OrgMajorMapper;
import com.leave.approval.mapper.ScopeMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.DataScopeService;
import com.leave.approval.service.ScopeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 授权粒度 API 测试：viewLevel=MAJOR（学院分管领导）的授权止于专业。
 *
 * <p>这组用例走真实的 Controller → Service → GlobalExceptionHandler 链路，
 * 用 MockMvc 断言"改 URL 也拿不到个人明细"，避免只靠前端隐藏按钮造成假安全。
 * 除汇总接口外，个人级与班级级入口全部必须返回 403。
 */
class ScopeControllerMajorScopeTest {

    private static final Long LEADER_ID = 1001L;
    private static final Long STUDENT_LEVEL_USER_ID = 1002L;

    private MockMvc mvc;
    private UserContext userContext;
    private DataScopeService dataScope;
    private ScopeMapper scopeMapper;
    private SysUserMapper userMapper;
    private OrgClassMapper classMapper;
    private OrgMajorMapper majorMapper;
    private OrgCollegeMapper collegeMapper;

    @BeforeEach
    void setUp() {
        userContext = new UserContext(null);
        dataScope = mock(DataScopeService.class);
        scopeMapper = mock(ScopeMapper.class);
        userMapper = mock(SysUserMapper.class);
        classMapper = mock(OrgClassMapper.class);
        majorMapper = mock(OrgMajorMapper.class);
        collegeMapper = mock(OrgCollegeMapper.class);
        AuditLogMapper auditLogMapper = mock(AuditLogMapper.class);

        ScopeService service = new ScopeService(userMapper, classMapper, collegeMapper, majorMapper,
                scopeMapper, auditLogMapper, dataScope, new ObjectMapper(),
                Clock.fixed(Instant.parse("2026-12-15T02:00:00Z"), ZoneId.of("Asia/Shanghai")));

        mvc = MockMvcBuilders.standaloneSetup(new ScopeController(service, userContext))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // 学院分管领导：职责角色齐备，但可下钻层级只到专业
        when(dataScope.enrich(any(SysUser.class))).thenAnswer(inv -> inv.getArgument(0));
        when(dataScope.roleCodes(anyLong())).thenReturn(Set.of("COLLEGE_LEADER"));
        when(dataScope.viewLevel(LEADER_ID)).thenReturn("MAJOR");
        when(dataScope.scopeLevel(LEADER_ID)).thenReturn("COLLEGE");
        when(dataScope.visibleClassIds(LEADER_ID)).thenReturn(Set.of(1L));
        when(userMapper.selectById(anyLong())).thenAnswer(inv -> user(inv.getArgument(0), "方伟"));
    }

    @AfterEach
    void tearDown() {
        userContext.clear();
    }

    private SysUser user(Long id, String name) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setRealName(name);
        u.setStudentNo(id == LEADER_ID ? null : "2024000001");
        u.setUsername("leader1");
        u.setEnabled(1);
        return u;
    }

    private void loginAsLeader() {
        userContext.set(new LoginUser(LEADER_ID, "leader1", "COLLEGE_LEADER"));
    }

    // ------------------------- 个人级接口：必须 403 -------------------------

    @Test
    @DisplayName("学院领导读取指定学生的请假记录：403")
    void leaderCannotReadStudentLeaves() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/students/6/leaves"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导读取学生月度详情：403")
    void leaderCannotReadMonthStudentDetail() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/month/students/6").param("month", "2026-12"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按姓名筛选名册（可反推个人状态）：403")
    void leaderCannotFilterRosterByKeyword() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/students").param("keyword", "王艳"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按 studentId 筛选名册：403")
    void leaderCannotFilterRosterByStudentId() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/students").param("studentId", "6"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按班级下钻名册：403")
    void leaderCannotFilterRosterByClassId() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/students").param("classId", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导读取班级逐人名册：403")
    void leaderCannotReadClassRoster() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/classes/1/students"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按班级拉月度台账（逐人明细）：403")
    void leaderCannotReadMonthlyLedgerByClass() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/month").param("month", "2026-12").param("classId", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按姓名筛选月度台账：403")
    void leaderCannotFilterMonthlyLedgerByKeyword() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/month").param("month", "2026-12").param("keyword", "王"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    @Test
    @DisplayName("学院领导按班级导出月度台账：403")
    void leaderCannotExportMonthlyLedgerByClass() throws Exception {
        loginAsLeader();
        mvc.perform(get("/api/scope/month/export").param("month", "2026-12").param("classId", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("止于专业")));
    }

    // ------------------------- 汇总接口：仍然可用 -------------------------

    @Test
    @DisplayName("学院领导按专业汇总查名册：200 且只返回专业汇总，不含学生行")
    void leaderCanReadMajorAggregate() throws Exception {
        loginAsLeader();

        OrgClass cls = new OrgClass();
        cls.setId(1L);
        cls.setCollegeId(1L);
        cls.setMajorId(10L);
        cls.setName("软件工程2301班");
        cls.setGrade("2023");
        cls.setEnabled(1);
        when(classMapper.selectBatchIds(anyCollection())).thenReturn(List.of(cls));

        OrgMajor major = new OrgMajor();
        major.setId(10L);
        major.setCollegeId(1L);
        major.setName("软件工程");
        major.setEnabled(1);
        when(majorMapper.selectById(anyLong())).thenReturn(major);

        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(studentRow(6L, 1L));
        rows.add(studentRow(7L, 1L));
        when(scopeMapper.selectStudentUserIdsByClasses(anyList())).thenReturn(rows);
        when(scopeMapper.leavesByStudents(anyList(), any(), any())).thenReturn(List.of());
        when(scopeMapper.pendingByStudents(anyList())).thenReturn(List.of());
        when(userMapper.selectBatchIds(anyCollection())).thenReturn(List.of(user(6L, "王艳"), user(7L, "叶娜")));

        mvc.perform(get("/api/scope/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewLevel").value("MAJOR"))
                .andExpect(jsonPath("$.data.students").isEmpty())
                .andExpect(jsonPath("$.data.majors[0].majorName").value("软件工程"))
                .andExpect(jsonPath("$.data.majors[0].studentCount").value(2))
                .andExpect(jsonPath("$.data.majors[0].classCount").value(1));
    }

    @Test
    @DisplayName("对照：可下钻到学生的岗位不受这条限制（拒绝原因不是授权层级）")
    void studentLevelRoleIsNotBlockedByMajorGuard() throws Exception {
        when(dataScope.roleCodes(anyLong())).thenReturn(Set.of("ATTENDANCE"));
        when(dataScope.viewLevel(STUDENT_LEVEL_USER_ID)).thenReturn("STUDENT");
        when(userMapper.selectById(anyLong())).thenAnswer(inv -> user(inv.getArgument(0), "施文"));
        userContext.set(new LoginUser(STUDENT_LEVEL_USER_ID, "attendance1", "ATTENDANCE"));

        // 授权集合为空时由"对象级守卫"拒绝，说明 MAJOR 的层级守卫没有误伤其他岗位
        mvc.perform(get("/api/scope/students/6/leaves"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("无权查看该学生")))
                .andExpect(jsonPath("$.message").value(not(containsString("止于专业"))));
    }

    private Map<String, Object> studentRow(Long userId, Long classId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("userId", userId);
        row.put("classId", classId);
        return row;
    }
}
