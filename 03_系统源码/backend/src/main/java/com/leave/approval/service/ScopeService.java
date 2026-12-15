package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.AttentionRules;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.OrgMajorMapper;
import com.leave.approval.mapper.ScopeMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 职责工作台：把授权范围渲染成可下钻的班级名册。
 *
 * <p>可见班级 = 直接班级范围 ∪ 学院范围展开的全部班级（统一由
 * {@link DataScopeService#visibleClassIds(Long)} 解析，本类不再自己算一套）。
 * 名册字段只给履职信息，不返回请假原因、去向、附件。越权访问具体班级写审计 DENIED。
 *
 * <p>下钻层级固定为 学院 → 专业 → 班级 → 学生个人，与考勤、学院领导等岗位共用同一套
 * 组织结构解析，保证同一账号在不同页面看到的班级集合完全一致。
 */
@Service
public class ScopeService {

    /** 可访问班级职责工作台的角色。 */
    private static final Set<String> SCOPE_ROLES =
            Set.of("COUNSELOR", "ATTENDANCE", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE");

    private final SysUserMapper userMapper;
    private final OrgClassMapper classMapper;
    private final OrgCollegeMapper collegeMapper;
    private final OrgMajorMapper majorMapper;
    private final ScopeMapper scopeMapper;
    private final AuditLogMapper auditLogMapper;
    private final DataScopeService scopeService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ScopeService(SysUserMapper userMapper, OrgClassMapper classMapper, OrgCollegeMapper collegeMapper,
                        OrgMajorMapper majorMapper, ScopeMapper scopeMapper, AuditLogMapper auditLogMapper,
                        DataScopeService scopeService, ObjectMapper objectMapper, Clock clock) {
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.scopeMapper = scopeMapper;
        this.auditLogMapper = auditLogMapper;
        this.scopeService = scopeService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }

    private LocalDate parseDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) {
            return LocalDate.now(clock);
        }
        try {
            return LocalDate.parse(dateStr.trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException(400, "日期格式应为 yyyy-MM-dd");
        }
    }

    /** 当前账号可见的班级 ID 集合：口径统一由数据范围服务解析。 */
    public Set<Long> visibleClassIds(SysUser me) {
        return scopeService.visibleClassIds(me.getId());
    }

    /** 岗位校验：只有列入职责范围的角色能进入班级工作台。 */
    private void requireScopeRole(SysUser me, Long targetClassId, String note) {
        if (!scopeService.roleCodes(me.getId()).stream().anyMatch(SCOPE_ROLES::contains)) {
            audit(me, "SCOPE_CLASS_VIEW", targetClassId, "DENIED", note);
            throw new BusinessException(403, "无权限访问班级工作台");
        }
    }

    /**
     * 授权粒度守卫：viewLevel=MAJOR（学院分管领导）的授权止于专业。
     *
     * <p>个人级接口必须在服务端拒绝，不能让前端"隐藏按钮"充当权限：
     * 直接改 URL 就能拿到某个学生的请假记录，等于把授权层级作废。
     * 拒绝时写一条 DENIED 审计，和越权访问其他对象的口径保持一致。
     */
    private void denyPersonalScope(SysUser me, String action, Long targetId, String note) {
        if ("MAJOR".equals(scopeService.viewLevel(me.getId()))) {
            audit(me, action, targetId, "DENIED", note);
            throw new BusinessException(403, "本岗位授权止于专业：不提供学生个人请假明细");
        }
    }

    /** 默认看不到请假原因的岗位：关注提示只能要求核实返校/在校情况。 */
    private static final Set<String> NO_REASON_ROLES = Set.of("ATTENDANCE", "DORM", "MANAGER", "TEACHER");

    /**
     * 不提供分析性指标的岗位。
     *
     * <p>考勤岗的职责是"点名、核实谁在不在校"，只需要状态、时间和导航计数；
     * 请假率、人均天数、关注信号、同班排名属于研判口径，需要单独授权，
     * 不能因为"顺手做了个台账"就默认继承。
     */
    private static final Set<String> NO_ANALYSIS_ROLES = Set.of("ATTENDANCE");

    private boolean reasonVisible(SysUser me) {
        return scopeService.roleCodes(me.getId()).stream().noneMatch(NO_REASON_ROLES::contains);
    }

    /** 是否提供分析性指标（同班均值、名次、关注信号）与批量导出。 */
    private boolean analysisVisible(SysUser me) {
        return scopeService.roleCodes(me.getId()).stream().noneMatch(NO_ANALYSIS_ROLES::contains);
    }

    // ============================ 层级树 ============================

    /**
     * 组织层级树：学院 → 专业 → 班级，每级带在册 / 在假 / 待审计数。
     *
     * <p>只返回授权范围内的节点；未授权的学院 / 专业 / 班级不出现在树里，
     * 也就无法通过前端参数越权下钻。
     */
    public Map<String, Object> tree(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        requireScopeRole(me, null, "非职责岗位访问组织层级");
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        Set<Long> classIds = visibleClassIds(me);
        List<OrgClass> classes = enabledClasses(classIds);
        List<Long> ordered = classes.stream().map(OrgClass::getId).toList();

        Map<Long, Long> onLeave = countMap(scopeMapper.countOnLeaveByClasses(ordered, dayStart, dayEnd), "onLeave");
        Map<Long, Long> pending = countMap(scopeMapper.countPendingByClasses(ordered), "pending");
        Map<Long, Long> studentCount = studentCountByClass(ordered);
        Map<Long, String> counselors = counselorNames(ordered);

        Map<Long, Long> collegeOnLeave = new HashMap<>();
        Map<Long, Long> collegePending = new HashMap<>();
        Map<Long, Long> collegeStudents = new HashMap<>();
        Map<Long, Long> collegeClasses = new HashMap<>();
        Map<Long, Long> majorOnLeave = new HashMap<>();
        Map<Long, Long> majorPending = new HashMap<>();
        Map<Long, Long> majorStudents = new HashMap<>();
        Map<Long, Long> majorClasses = new HashMap<>();
        Map<Long, OrgCollege> colleges = new LinkedHashMap<>();
        Map<Long, OrgMajor> majors = new LinkedHashMap<>();

        for (OrgClass c : classes) {
            long s = studentCount.getOrDefault(c.getId(), 0L);
            long ol = onLeave.getOrDefault(c.getId(), 0L);
            long pd = pending.getOrDefault(c.getId(), 0L);
            if (c.getCollegeId() != null) {
                collegeStudents.merge(c.getCollegeId(), s, Long::sum);
                collegeOnLeave.merge(c.getCollegeId(), ol, Long::sum);
                collegePending.merge(c.getCollegeId(), pd, Long::sum);
                collegeClasses.merge(c.getCollegeId(), 1L, Long::sum);
                colleges.putIfAbsent(c.getCollegeId(), collegeMapper.selectById(c.getCollegeId()));
            }
            if (c.getMajorId() != null) {
                majorStudents.merge(c.getMajorId(), s, Long::sum);
                majorOnLeave.merge(c.getMajorId(), ol, Long::sum);
                majorPending.merge(c.getMajorId(), pd, Long::sum);
                majorClasses.merge(c.getMajorId(), 1L, Long::sum);
                majors.putIfAbsent(c.getMajorId(), majorMapper.selectById(c.getMajorId()));
            }
        }

        List<Map<String, Object>> collegeItems = new ArrayList<>();
        Map<Long, Map<String, Object>> collegeById = new LinkedHashMap<>();
        for (OrgCollege college : colleges.values()) {
            if (college == null) {
                continue;
            }
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("collegeId", college.getId());
            cm.put("name", college.getName());
            cm.put("classCount", collegeClasses.getOrDefault(college.getId(), 0L));
            cm.put("studentCount", collegeStudents.getOrDefault(college.getId(), 0L));
            cm.put("onLeaveCount", collegeOnLeave.getOrDefault(college.getId(), 0L));
            cm.put("pendingCount", collegePending.getOrDefault(college.getId(), 0L));
            cm.put("majors", new ArrayList<Map<String, Object>>());
            collegeItems.add(cm);
            collegeById.put(college.getId(), cm);
        }

        List<Map<String, Object>> majorItems = new ArrayList<>();
        Map<Long, Map<String, Object>> majorById = new LinkedHashMap<>();
        for (OrgMajor major : majors.values()) {
            if (major == null) {
                continue;
            }
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("majorId", major.getId());
            mm.put("collegeId", major.getCollegeId());
            mm.put("name", major.getName());
            mm.put("classCount", majorClasses.getOrDefault(major.getId(), 0L));
            mm.put("studentCount", majorStudents.getOrDefault(major.getId(), 0L));
            mm.put("onLeaveCount", majorOnLeave.getOrDefault(major.getId(), 0L));
            mm.put("pendingCount", majorPending.getOrDefault(major.getId(), 0L));
            mm.put("classes", new ArrayList<Map<String, Object>>());
            majorItems.add(mm);
            majorById.put(major.getId(), mm);
        }

        // 挂载：班级 → 专业 → 学院
        for (OrgClass c : classes) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("classId", c.getId());
            item.put("name", c.getName());
            item.put("grade", c.getGrade());
            item.put("majorId", c.getMajorId());
            item.put("collegeId", c.getCollegeId());
            item.put("counselorName", counselors.get(c.getId()));
            item.put("studentCount", studentCount.getOrDefault(c.getId(), 0L));
            item.put("onLeaveCount", onLeave.getOrDefault(c.getId(), 0L));
            item.put("pendingCount", pending.getOrDefault(c.getId(), 0L));
            Map<String, Object> major = majorById.get(c.getMajorId());
            if (major != null) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = (List<Map<String, Object>>) major.get("classes");
                list.add(item);
            }
        }
        for (Map<String, Object> mm : majorItems) {
            Map<String, Object> college = collegeById.get(mm.get("collegeId"));
            if (college != null) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = (List<Map<String, Object>>) college.get("majors");
                list.add(mm);
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("scopeLevel", scopeService.scopeLevel(me.getId()));
        data.put("viewLevel", scopeService.viewLevel(me.getId()));
        data.put("colleges", collegeItems);
        data.put("total", classes.size());
        return data;
    }

    // ============================ 班级列表 ============================

    /** 班级工作台列表：在册人数、当日在假、待审批，并附带辅导员与专业。 */
    public Map<String, Object> listClasses(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        requireScopeRole(me, null, "非职责岗位访问班级工作台");
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        Set<Long> classIds = visibleClassIds(me);
        List<OrgClass> classes = enabledClasses(classIds);
        List<Long> ordered = classes.stream().map(OrgClass::getId).toList();

        Map<Long, Long> onLeave = countMap(scopeMapper.countOnLeaveByClasses(ordered, dayStart, dayEnd), "onLeave");
        Map<Long, Long> pending = countMap(scopeMapper.countPendingByClasses(ordered), "pending");
        Map<Long, Long> studentCount = studentCountByClass(ordered);
        Map<Long, String> counselors = counselorNames(ordered);

        List<Map<String, Object>> items = new ArrayList<>();
        for (OrgClass c : classes) {
            OrgCollege college = c.getCollegeId() == null ? null : collegeMapper.selectById(c.getCollegeId());
            OrgMajor major = c.getMajorId() == null ? null : majorMapper.selectById(c.getMajorId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("classId", c.getId());
            m.put("name", c.getName());
            m.put("grade", c.getGrade());
            m.put("majorId", c.getMajorId());
            m.put("majorName", major == null ? null : major.getName());
            m.put("collegeId", c.getCollegeId());
            m.put("collegeName", college == null ? null : college.getName());
            m.put("counselorName", counselors.get(c.getId()));
            m.put("studentCount", studentCount.getOrDefault(c.getId(), 0L));
            m.put("onLeaveCount", onLeave.getOrDefault(c.getId(), 0L));
            m.put("pendingCount", pending.getOrDefault(c.getId(), 0L));
            items.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("scopeLevel", scopeService.scopeLevel(me.getId()));
        data.put("viewLevel", scopeService.viewLevel(me.getId()));
        data.put("items", items);
        data.put("total", items.size());
        return data;
    }

    // ============================ 班级名册 ============================

    /** 班级名册：对象级守卫，越权记审计 DENIED；只返回履职字段。 */
    public Map<String, Object> classStudents(LoginUser login, Long classId, String dateStr, String keyword) {
        SysUser me = requireUser(login);
        requireScopeRole(me, classId, "非职责岗位访问班级名册");
        // 班级名册是逐人明细，低于"专业"授权层级，学院分管领导不能看
        denyPersonalScope(me, "SCOPE_CLASS_VIEW", classId, "学院领导越权访问班级个人名册");
        Set<Long> visible = visibleClassIds(me);
        if (classId == null || !visible.contains(classId)) {
            audit(me, "SCOPE_CLASS_VIEW", classId, "DENIED", "越权访问班级名册");
            throw new BusinessException(403, "无权查看该班级名册");
        }
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        OrgClass org = classMapper.selectById(classId);
        List<Long> studentIds = scopeMapper.selectStudentUserIdsByClass(classId);
        Map<Long, Map<String, Object>> leaves = indexByStudent(scopeMapper.leavesByStudents(studentIds, dayStart, dayEnd));
        Map<Long, Map<String, Object>> pending = indexByStudent(scopeMapper.pendingByStudents(studentIds));

        List<SysUser> students = studentIds.isEmpty() ? List.of() : userMapper.selectBatchIds(studentIds);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();

        // 在册口径先固定：摘要里的在册/在假/待审必须是全班数，不能随关键字筛选缩水；
        // 命中数另用 matched 表达，避免"搜一个人，全班的在册人数都变成 1"。
        List<SysUser> active = new ArrayList<>();
        for (SysUser s : students) {
            if (s.getEnabled() == null || s.getEnabled() != 0) {
                active.add(s);
            }
        }
        long onLeaveTotal = active.stream()
                .filter(s -> leaves.get(s.getId()) != null)
                .count();
        long pendingTotal = active.stream()
                .filter(s -> leaves.get(s.getId()) == null && pending.get(s.getId()) != null)
                .count();

        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysUser s : active) {
            if (!kw.isEmpty()
                    && !(contains(s.getRealName(), kw) || contains(s.getStudentNo(), kw) || contains(s.getUsername(), kw))) {
                continue;
            }
            Map<String, Object> leave = leaves.get(s.getId());
            Map<String, Object> pend = pending.get(s.getId());
            String status = leave != null ? "ON_LEAVE" : (pend != null ? "PENDING" : "NONE");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("studentId", s.getId());
            row.put("name", s.getRealName());
            row.put("studentNo", s.getStudentNo());
            row.put("leaveStatus", status);
            if (leave != null) {
                row.put("typeName", leave.get("typeName"));
                row.put("startTime", leave.get("startTime"));
                row.put("endTime", leave.get("endTime"));
                row.put("days", leave.get("days"));
                row.put("leaveDate", leave.get("leaveDate"));
                row.put("periodSlot", leave.get("periodSlot"));
                row.put("requestId", leave.get("requestId"));
                row.put("requestNo", leave.get("requestNo"));
            } else if (pend != null) {
                // 待审也带上假别与时段：名册要能一眼看出"这个学生在申请什么、哪天开始"
                row.put("typeName", pend.get("typeName"));
                row.put("startTime", pend.get("startTime"));
                row.put("endTime", pend.get("endTime"));
                row.put("days", pend.get("days"));
                row.put("leaveDate", pend.get("leaveDate"));
                row.put("periodSlot", pend.get("periodSlot"));
                row.put("requestId", pend.get("requestId"));
                row.put("requestNo", pend.get("requestNo"));
            }
            rows.add(row);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("studentCount", active.size());
        summary.put("onLeave", onLeaveTotal);
        summary.put("pending", pendingTotal);
        summary.put("matched", rows.size());

        Map<String, Object> classInfo = new LinkedHashMap<>();
        classInfo.put("classId", classId);
        classInfo.put("name", org == null ? null : org.getName());
        classInfo.put("grade", org == null ? null : org.getGrade());
        classInfo.put("majorId", org == null ? null : org.getMajorId());
        classInfo.put("majorName", org == null || org.getMajorId() == null
                ? null : nameOfMajor(org.getMajorId()));
        classInfo.put("collegeId", org == null ? null : org.getCollegeId());
        classInfo.put("collegeName", org == null || org.getCollegeId() == null
                ? null : nameOfCollege(org.getCollegeId()));
        classInfo.put("counselorName", counselorNames(List.of(classId)).get(classId));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("class", classInfo);
        data.put("summary", summary);
        data.put("students", rows);
        return data;
    }

    // ============================ 四级视角学生明细 ============================

    /**
     * 按 学院 / 专业 / 班级 / 学生个人 四级取当日考勤明细。
     *
     * <p>四个层级共用一张学生表：选中学院就列出该学院全部学生，选中专业列出该专业学生，
     * 选中班级列出本班学生，选中学生则只返回该生一行。范围始终受授权集合约束，
     * 传了未授权的 id 一律按越权拒绝。
     */
    public Map<String, Object> scopeStudents(LoginUser login, Long collegeId, Long majorId,
                                             Long classId, Long studentId, String dateStr, String keyword) {
        SysUser me = requireUser(login);
        requireScopeRole(me, classId, "非职责岗位访问名册明细");
        // 学院分管领导只能看学院/专业汇总：传 studentId 或 keyword 会退化成按个人筛选，
        // 汇总计数照样能反推出某个学生的状态，所以一律拒绝；classId 属于专业以下的层级，也拒绝。
        if ("MAJOR".equals(scopeService.viewLevel(me.getId()))
                && (studentId != null || classId != null || (keyword != null && !keyword.isBlank()))) {
            audit(me, "SCOPE_STUDENT_VIEW", studentId != null ? studentId : classId, "DENIED",
                    "学院领导按个人或班级筛选名册");
            throw new BusinessException(403, "本岗位授权止于专业：名册只按学院 / 专业汇总，不支持按班级或个人筛选");
        }
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        Set<Long> visible = visibleClassIds(me);
        List<OrgClass> scope = enabledClasses(visible);
        if (classId != null) {
            if (!visible.contains(classId)) {
                audit(me, "SCOPE_STUDENT_VIEW", classId, "DENIED", "越权访问班级学生明细");
                throw new BusinessException(403, "无权查看该班级学生明细");
            }
            final Long cid = classId;
            scope.removeIf(c -> !c.getId().equals(cid));
        } else if (majorId != null) {
            scope.removeIf(c -> !majorId.equals(c.getMajorId()));
        } else if (collegeId != null) {
            scope.removeIf(c -> !collegeId.equals(c.getCollegeId()));
        }
        if (scope.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("date", date.toString());
            empty.put("students", List.of());
            empty.put("summary", summaryOf(0, 0, 0, 0, 0));
            empty.put("scope", scopeInfo(collegeId, majorId, classId));
            return empty;
        }

        List<Long> classIds = scope.stream().map(OrgClass::getId).toList();
        Map<Long, Long> studentCount = studentCountByClass(classIds);
        Map<Long, Map<String, Object>> leaves = indexByStudent(
                scopeMapper.leavesByStudents(allStudents(classIds), dayStart, dayEnd));
        Map<Long, Map<String, Object>> pending = indexByStudent(scopeMapper.pendingByStudents(allStudents(classIds)));

        Map<Long, OrgClass> classById = new LinkedHashMap<>();
        for (OrgClass c : scope) {
            classById.put(c.getId(), c);
        }
        Map<Long, SysUser> users = new HashMap<>();
        List<Long> studentIds = allStudents(classIds);
        if (!studentIds.isEmpty()) {
            for (SysUser u : userMapper.selectBatchIds(studentIds)) {
                users.put(u.getId(), u);
            }
        }
        Map<Long, Long> classOfStudent = new HashMap<>();
        for (Map<String, Object> row : scopeMapper.selectStudentUserIdsByClasses(classIds)) {
            Long sid = number(row.get("userId"));
            Long cid = number(row.get("classId"));
            if (sid != null && cid != null) {
                classOfStudent.put(sid, cid);
            }
        }

        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        long onLeaveTotal = 0;
        long pendingTotal = 0;
        for (Map.Entry<Long, Long> entry : classOfStudent.entrySet()) {
            SysUser s = users.get(entry.getKey());
            if (s == null || (s.getEnabled() != null && s.getEnabled() == 0)) {
                continue;
            }
            if (studentId != null && !studentId.equals(s.getId())) {
                continue;
            }
            if (!kw.isEmpty() && !(contains(s.getRealName(), kw) || contains(s.getStudentNo(), kw)
                    || contains(s.getUsername(), kw))) {
                continue;
            }
            Map<String, Object> leave = leaves.get(s.getId());
            Map<String, Object> pend = pending.get(s.getId());
            String status = leave != null ? "ON_LEAVE" : (pend != null ? "PENDING" : "NONE");
            if (leave != null) {
                onLeaveTotal++;
            } else if (pend != null) {
                pendingTotal++;
            }
            OrgClass org = classById.get(entry.getValue());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("studentId", s.getId());
            row.put("name", s.getRealName());
            row.put("studentNo", s.getStudentNo());
            row.put("classId", org == null ? null : org.getId());
            row.put("className", org == null ? null : org.getName());
            row.put("grade", org == null ? null : org.getGrade());
            row.put("majorId", org == null ? null : org.getMajorId());
            row.put("majorName", org == null || org.getMajorId() == null ? null : nameOfMajor(org.getMajorId()));
            row.put("collegeId", org == null ? null : org.getCollegeId());
            row.put("collegeName", org == null || org.getCollegeId() == null ? null : nameOfCollege(org.getCollegeId()));
            row.put("leaveStatus", status);
            if (leave != null) {
                row.put("typeName", leave.get("typeName"));
                row.put("startTime", leave.get("startTime"));
                row.put("endTime", leave.get("endTime"));
                row.put("days", leave.get("days"));
                row.put("leaveDate", leave.get("leaveDate"));
                row.put("periodSlot", leave.get("periodSlot"));
                row.put("requestId", leave.get("requestId"));
                row.put("requestNo", leave.get("requestNo"));
            } else if (pend != null) {
                // 待审也带上假别与时段：名册要能一眼看出"这个学生在申请什么、哪天开始"
                row.put("typeName", pend.get("typeName"));
                row.put("startTime", pend.get("startTime"));
                row.put("endTime", pend.get("endTime"));
                row.put("days", pend.get("days"));
                row.put("leaveDate", pend.get("leaveDate"));
                row.put("periodSlot", pend.get("periodSlot"));
                row.put("requestId", pend.get("requestId"));
                row.put("requestNo", pend.get("requestNo"));
            }
            rows.add(row);
        }

        long total = studentCount.values().stream().mapToLong(Long::longValue).sum();
        String viewLevel = scopeService.viewLevel(me.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("scopeLevel", scopeService.scopeLevel(me.getId()));
        data.put("viewLevel", viewLevel);
        data.put("scope", scopeInfo(collegeId, majorId, classId));
        if ("MAJOR".equals(viewLevel)) {
            // 学院分管领导的最大下钻粒度止于专业：不返回逐人请假状态/单号，只给专业级汇总。
            // 需要看个人请假的岗位（院长/党政联席会/管理员/考勤）不受影响。
            data.put("students", List.of());
            data.put("majors", majorAggregates(scope, classOfStudent, users, leaves, pending));
        } else {
            data.put("students", rows);
        }
        data.put("summary", summaryOf(total, onLeaveTotal, pendingTotal, rows.size(), scope.size()));
        return data;
    }

    /**
     * 专业级汇总：每个专业的学生数、在假人数、待审人数与班级数。
     *
     * <p>供学院分管领导（viewLevel=MAJOR）使用，避免把学生个人请假明细下发到只授权到专业的岗位。
     * 这里不做"按姓名/学号筛选"：单学生的汇总行本身就能反推个人状态，筛选入口必须在控制器层拒绝。
     */
    private List<Map<String, Object>> majorAggregates(List<OrgClass> scope,
                                                      Map<Long, Long> classOfStudent,
                                                      Map<Long, SysUser> users,
                                                      Map<Long, Map<String, Object>> leaves,
                                                      Map<Long, Map<String, Object>> pending) {
        Map<Long, long[]> counters = new LinkedHashMap<>();
        Map<Long, Set<Long>> classSets = new LinkedHashMap<>();
        for (OrgClass org : scope) {
            if (org.getMajorId() == null) {
                continue;
            }
            counters.computeIfAbsent(org.getMajorId(), k -> new long[3]);
            classSets.computeIfAbsent(org.getMajorId(), k -> new LinkedHashSet<>()).add(org.getId());
        }
        for (Map.Entry<Long, Long> entry : classOfStudent.entrySet()) {
            SysUser s = users.get(entry.getKey());
            if (s == null || (s.getEnabled() != null && s.getEnabled() == 0)) {
                continue;
            }
            OrgClass org = null;
            for (OrgClass c : scope) {
                if (c.getId().equals(entry.getValue())) {
                    org = c;
                    break;
                }
            }
            if (org == null || org.getMajorId() == null) {
                continue;
            }
            long[] counter = counters.computeIfAbsent(org.getMajorId(), k -> new long[3]);
            counter[0]++;
            if (leaves.containsKey(s.getId())) {
                counter[1]++;
            } else if (pending.containsKey(s.getId())) {
                counter[2]++;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<Long, long[]> entry : counters.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("majorId", entry.getKey());
            row.put("majorName", nameOfMajor(entry.getKey()));
            row.put("classCount", classSets.getOrDefault(entry.getKey(), Set.of()).size());
            row.put("studentCount", entry.getValue()[0]);
            row.put("onLeave", entry.getValue()[1]);
            row.put("pending", entry.getValue()[2]);
            out.add(row);
        }
        return out;
    }

    /**
     * 个人视角：某个学生本人的请假记录。
     *
     * <p>对象级守卫：学生必须落在授权范围内，否则 403 并写审计 DENIED。
     */
    public Map<String, Object> studentLeaves(LoginUser login, Long studentId, Integer limitParam) {
        SysUser me = requireUser(login);
        requireScopeRole(me, null, "非职责岗位访问学生请假记录");
        denyPersonalScope(me, "SCOPE_STUDENT_VIEW", studentId, "学院领导越权访问学生请假记录");
        int limit = limitParam == null || limitParam < 1 ? 20 : Math.min(limitParam, 100);
        if (studentId == null) {
            throw new BusinessException(400, "缺少学生标识");
        }
        // 该生必须属于授权范围内的某个班级
        Set<Long> visible = visibleClassIds(me);
        List<Long> classIds = new ArrayList<>(visible);
        boolean inScope = classIds.isEmpty() ? false
                : scopeMapper.selectStudentUserIdsByClasses(classIds).stream()
                .anyMatch(r -> studentId.equals(number(r.get("userId"))));
        if (!inScope) {
            audit(me, "SCOPE_STUDENT_VIEW", studentId, "DENIED", "越权访问学生请假记录");
            throw new BusinessException(403, "无权查看该学生的请假记录");
        }
        SysUser student = userMapper.selectById(studentId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("student", student == null ? null : Map.of(
                "studentId", student.getId(),
                "name", student.getRealName() == null ? "" : student.getRealName(),
                "studentNo", student.getStudentNo() == null ? "" : student.getStudentNo()));
        data.put("items", scopeMapper.selectStudentLeaves(studentId, limit));
        return data;
    }

    private Map<String, Object> scopeInfo(Long collegeId, Long majorId, Long classId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("collegeId", collegeId);
        m.put("collegeName", collegeId == null ? null : nameOfCollege(collegeId));
        m.put("majorId", majorId);
        m.put("majorName", majorId == null ? null : nameOfMajor(majorId));
        m.put("classId", classId);
        m.put("className", classId == null ? null : nameOfClass(classId));
        return m;
    }

    private Map<String, Object> summaryOf(long studentCount, long onLeave, long pending, long matched, long classCount) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("studentCount", studentCount);
        m.put("onLeave", onLeave);
        m.put("pending", pending);
        m.put("matched", matched);
        m.put("classCount", classCount);
        return m;
    }

    // ============================ 月度请假台账 ============================

    /** 有效请假的状态集合：已批准及之后，才算"真的请了假"。 */
    private static final List<String> VALID_STATUS =
            List.of("APPROVED", "ON_LEAVE", "COMPLETED", "ARCHIVED");

    /**
     * 解析月份参数：接受 {@code yyyy-MM} 或 {@code yyyy-MM-dd}，缺省为当月。
     *
     * <p>台账以"月"为周期，前端只传月份，不传区间，避免出现"半个月"这种考勤上无意义的区间。
     */
    private LocalDate parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return LocalDate.now(clock).withDayOfMonth(1);
        }
        String v = month.trim();
        try {
            if (v.length() == 7) {
                return LocalDate.parse(v + "-01");
            }
            return LocalDate.parse(v).withDayOfMonth(1);
        } catch (DateTimeParseException e) {
            throw new BusinessException(400, "月份格式应为 yyyy-MM");
        }
    }

    /**
     * 月度请假台账：按当前作用域返回"直接下级"的汇总行。
     *
     * <p>层级由入参决定，返回的 level 告诉前端该画哪张表：
     * <ul>
     *   <li>只传 classId → STUDENT：本班每个学生本月的次数/天数/节数 + 关注信号</li>
     *   <li>传 majorId → CLASS：本专业各班汇总</li>
     *   <li>传 collegeId → MAJOR：本学院各专业汇总</li>
     *   <li>都不传 → COLLEGE：可见范围内各学院汇总</li>
     * </ul>
     *
     * <p>为什么不再用"左树 + 右表"：组织规模到 5 学院 × 12 专业 × 2 班时，左树会退化成
     * 上百行的滚动列表，而台账本质是"同一张表按层级逐级过滤"，面包屑下钻更省空间也更好导出。
     */
    public Map<String, Object> monthLedger(LoginUser login, String month, Long collegeId, Long majorId,
                                           Long classId, String keyword) {
        SysUser me = requireUser(login);
        requireScopeRole(me, classId, "非职责岗位访问月度考勤台账");
        // classId 会把台账降到"学生个人逐行"，keyword 也是按个人筛选；学院领导只能看专业及以上汇总
        if ("MAJOR".equals(scopeService.viewLevel(me.getId()))
                && (classId != null || (keyword != null && !keyword.isBlank()))) {
            audit(me, "SCOPE_MONTH_VIEW", classId, "DENIED", "学院领导按班级或个人筛选月度台账");
            throw new BusinessException(403, "本岗位授权止于专业：月度台账只到专业汇总，不提供班级逐人明细");
        }
        LocalDate first = parseMonth(month);
        LocalDateTime from = first.atStartOfDay();
        LocalDateTime to = first.plusMonths(1).atStartOfDay();

        Set<Long> visible = visibleClassIds(me);
        List<OrgClass> scope = narrow(visible, collegeId, majorId, classId, me);

        String level = classId != null ? "STUDENT"
                : majorId != null ? "CLASS"
                : collegeId != null ? "MAJOR" : "COLLEGE";

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("month", first.toString().substring(0, 7));
        data.put("level", level);
        data.put("scopeLevel", scopeService.scopeLevel(me.getId()));
        data.put("viewLevel", scopeService.viewLevel(me.getId()));
        data.put("scope", scopeInfo(collegeId, majorId, classId));
        data.put("canDrillStudent", "STUDENT".equals(scopeService.viewLevel(me.getId())));
        // 前端据此隐藏"请假率 / 人均天数 / 导出"这类分析性入口，避免按钮还在但点了 403
        data.put("analysisVisible", analysisVisible(me));

        if (scope.isEmpty()) {
            data.put("rows", List.of());
            data.put("summary", monthSummaryOf(0, 0, 0, 0, 0, 0, 0, 0, 0));
            return data;
        }

        List<Long> classIds = scope.stream().map(OrgClass::getId).toList();
        Map<Long, Long> studentCount = studentCountByClass(classIds);
        // 当前在假是"此刻"的状态，与月份无关；台账里保留它是为了让老师知道谁现在还没回来
        LocalDate today = LocalDate.now(clock);
        Map<Long, Long> onLeaveNow = countMap(
                scopeMapper.countOnLeaveByClasses(classIds, today.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                "onLeave");

        if ("STUDENT".equals(level)) {
            // 学生级用"按学生"的聚合，班级级用"按班级"的聚合，两者键不同，不能混用
            Map<Long, Map<String, Object>> studentAgg = indexBy(
                    scopeMapper.monthByStudent(classIds, from, to), "studentId");
            List<Map<String, Object>> rows = studentRows(scope.get(0), studentAgg, keyword, from, to, today,
                    analysisVisible(me));
            data.put("rows", rows);
            data.put("summary", monthSummaryOf(
                    total(studentCount), sum(studentAgg, "times"), sumDays(studentAgg),
                    sum(studentAgg, "periods"), sum(studentAgg, "pending"),
                    rows.stream().filter(r -> intOf(r.get("times")) > 0).count(),
                    onLeaveNow.values().stream().mapToLong(Long::longValue).sum(),
                    countSignals(rows, "HIGH"), 1));
            return data;
        }

        Map<Long, Map<String, Object>> classAgg = indexBy(scopeMapper.monthByClass(classIds, from, to), "classId");
        List<Map<String, Object>> rows = "CLASS".equals(level)
                ? classRows(scope, studentCount, classAgg, onLeaveNow)
                : groupRows(scope, studentCount, classAgg, onLeaveNow, "MAJOR".equals(level) ? "major" : "college");

        data.put("rows", rows);
        data.put("summary", monthSummaryOf(
                total(studentCount), sum(classAgg, "times"), sumDays(classAgg),
                sum(classAgg, "periods"), sum(classAgg, "pending"), sum(classAgg, "students"),
                onLeaveNow.values().stream().mapToLong(Long::longValue).sum(), 0, scope.size()));
        return data;
    }

    /** 学生级行：本班每个在册学生一行，没请假的也要出现（否则台账看不到"谁没请假"）。 */
    private List<Map<String, Object>> studentRows(OrgClass org, Map<Long, Map<String, Object>> agg,
                                                  String keyword, LocalDateTime from, LocalDateTime to,
                                                  LocalDate today, boolean analysisVisible) {
        List<Long> ids = scopeMapper.selectStudentUserIdsByClass(org.getId());
        if (ids.isEmpty()) {
            return List.of();
        }
        List<SysUser> users = userMapper.selectBatchIds(ids);
        Map<Long, Map<String, Object>> lastMap = indexBy(
                scopeMapper.monthLastLeaveByStudent(List.of(org.getId()), from, to), "studentId");
        // 当前是否在假是"此刻"的状态，与所选月份无关；台账里要能一眼看出谁还没回来
        Map<Long, Map<String, Object>> nowMap = indexBy(
                scopeMapper.leavesByStudents(ids, today.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                "studentId");
        Map<Long, Map<String, Integer>> typeMix = new HashMap<>();
        for (Map<String, Object> row : scopeMapper.monthTypeMixByStudents(List.of(org.getId()), from, to)) {
            Long sid = number(row.get("studentId"));
            if (sid == null) {
                continue;
            }
            typeMix.computeIfAbsent(sid, k -> new LinkedHashMap<>())
                    .merge(String.valueOf(row.get("typeName")), intOf(row.get("count")), Integer::sum);
        }
        Set<Long> activeIds = users.stream()
                .filter(student -> student.getEnabled() == null || student.getEnabled() != 0)
                .map(SysUser::getId).collect(java.util.stream.Collectors.toSet());

        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysUser s : users) {
            if (s.getEnabled() != null && s.getEnabled() == 0) {
                continue;
            }
            if (!kw.isEmpty() && !(contains(s.getRealName(), kw) || contains(s.getStudentNo(), kw)
                    || contains(s.getUsername(), kw))) {
                continue;
            }
            Map<String, Object> a = agg.getOrDefault(s.getId(), Map.of());
            int times = intOf(a.get("times"));
            double days = dblOf(a.get("days"));
            int pending = intOf(a.get("pending"));
            Map<String, Object> last = lastMap.getOrDefault(s.getId(), Map.of());
            Map<String, Object> now = nowMap.get(s.getId());
            String topType = null;
            int topTypeCount = 0;
            for (Map.Entry<String, Integer> e : typeMix.getOrDefault(s.getId(), Map.of()).entrySet()) {
                if (e.getValue() > topTypeCount) {
                    topType = e.getKey();
                    topTypeCount = e.getValue();
                }
            }
            List<AttentionRules.Signal> signals = analysisVisible
                    ? AttentionRules.evaluate(
                            times, days, dblOf(a.get("maxDays")),
                            intOf(a.get("bridgeCount")), intOf(a.get("shortCount")),
                            topType, topTypeCount, peerBaselineOf(agg, activeIds, s.getId()), "本月")
                    : List.of();

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("studentId", s.getId());
            row.put("name", s.getRealName());
            row.put("studentNo", s.getStudentNo());
            row.put("classId", org.getId());
            row.put("className", org.getName());
            row.put("times", times);
            row.put("days", round1(days));
            row.put("periods", intOf(a.get("periods")));
            row.put("pending", pending);
            row.put("maxDays", round1(dblOf(a.get("maxDays"))));
            row.put("lastType", last.get("typeName"));
            row.put("lastStart", last.get("startTime"));
            row.put("onLeave", now != null);
            row.put("nowType", now == null ? null : now.get("typeName"));
            row.put("state", now != null ? "ON_LEAVE" : (pending > 0 ? "PENDING" : (times > 0 ? "HAS_LEAVE" : "NONE")));
            row.put("signals", signals);
            row.put("attention", AttentionRules.levelOf(signals));
            rows.add(row);
        }
        rows.sort((x, y) -> {
            int c = Double.compare(dblOf(y.get("days")), dblOf(x.get("days")));
            return c != 0 ? c : Integer.compare(intOf(y.get("times")), intOf(x.get("times")));
        });
        return rows;
    }

    /** 班级级行：本专业每个班一行。 */
    private List<Map<String, Object>> classRows(List<OrgClass> scope, Map<Long, Long> studentCount,
                                                Map<Long, Map<String, Object>> agg, Map<Long, Long> onLeaveNow) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (OrgClass c : scope) {
            Map<String, Object> a = agg.getOrDefault(c.getId(), Map.of());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("classId", c.getId());
            row.put("majorId", c.getMajorId());
            row.put("collegeId", c.getCollegeId());
            row.put("name", c.getName());
            row.put("grade", c.getGrade());
            row.put("classCount", 1);
            fillAgg(row, a, studentCount.getOrDefault(c.getId(), 0L), onLeaveNow.getOrDefault(c.getId(), 0L));
            rows.add(row);
        }
        sortByDays(rows);
        return rows;
    }

    /** 专业 / 学院级行：把班级汇总往上卷。 */
    private List<Map<String, Object>> groupRows(List<OrgClass> scope, Map<Long, Long> studentCount,
                                                Map<Long, Map<String, Object>> agg, Map<Long, Long> onLeaveNow,
                                                String by) {
        Map<Long, Map<String, Object>> buckets = new LinkedHashMap<>();
        for (OrgClass c : scope) {
            Long key = "major".equals(by) ? c.getMajorId() : c.getCollegeId();
            if (key == null) {
                continue;
            }
            Map<String, Object> bucket = buckets.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", k);
                m.put("name", "major".equals(by) ? nameOfMajor(k) : nameOfCollege(k));
                m.put("collegeId", c.getCollegeId());
                m.put("majorId", "major".equals(by) ? k : null);
                m.put("classId", null);
                m.put("studentCount", 0L);
                m.put("classCount", 0L);
                m.put("times", 0L);
                m.put("days", 0d);
                m.put("periods", 0L);
                m.put("pending", 0L);
                m.put("students", 0L);
                m.put("onLeave", 0L);
                m.put("maxDays", 0d);
                return m;
            });
            Map<String, Object> a = agg.getOrDefault(c.getId(), Map.of());
            bucket.merge("studentCount", studentCount.getOrDefault(c.getId(), 0L), (x, y) -> addLong(x, y));
            bucket.merge("classCount", 1L, (x, y) -> addLong(x, y));
            bucket.merge("times", (long) intOf(a.get("times")), (x, y) -> addLong(x, y));
            bucket.merge("days", dblOf(a.get("days")), (x, y) -> addDbl(x, y));
            bucket.merge("periods", (long) intOf(a.get("periods")), (x, y) -> addLong(x, y));
            bucket.merge("pending", (long) intOf(a.get("pending")), (x, y) -> addLong(x, y));
            bucket.merge("students", (long) intOf(a.get("students")), (x, y) -> addLong(x, y));
            bucket.merge("onLeave", onLeaveNow.getOrDefault(c.getId(), 0L), (x, y) -> addLong(x, y));
            bucket.merge("maxDays", dblOf(a.get("maxDays")), (x, y) -> Math.max(dblOf(x), dblOf(y)));
        }
        List<Map<String, Object>> rows = new ArrayList<>(buckets.values());
        for (Map<String, Object> row : rows) {
            decorate(row);
        }
        sortByDays(rows);
        return rows;
    }

    private void fillAgg(Map<String, Object> row, Map<String, Object> a, long students, long onLeave) {
        row.put("studentCount", students);
        row.put("times", intOf(a.get("times")));
        row.put("days", round1(dblOf(a.get("days"))));
        row.put("periods", intOf(a.get("periods")));
        row.put("pending", intOf(a.get("pending")));
        row.put("leavers", intOf(a.get("students")));
        row.put("onLeave", onLeave);
        row.put("maxDays", round1(dblOf(a.get("maxDays"))));
        decorate(row);
    }

    /** 派生指标：请假率（人次 ÷ 在册）、人均天数、单次均长。 */
    private void decorate(Map<String, Object> row) {
        long students = longOf(row.get("studentCount"));
        double days = dblOf(row.get("days"));
        int times = intOf(row.get("times"));
        row.put("leaveRate", students > 0 ? round3(times * 1.0 / students) : null);
        row.put("avgDays", students > 0 ? round1(days / students) : null);
        row.put("avgPerLeave", times > 0 ? round1(days / times) : null);
        row.put("days", round1(days));
    }

    private void sortByDays(List<Map<String, Object>> rows) {
        rows.sort((x, y) -> {
            int c = Double.compare(dblOf(y.get("days")), dblOf(x.get("days")));
            if (c != 0) {
                return c;
            }
            c = Integer.compare(intOf(y.get("times")), intOf(x.get("times")));
            return c != 0 ? c : String.valueOf(x.get("name")).compareTo(String.valueOf(y.get("name")));
        });
    }

    /** 学生个人月度详情：本月的每一条申请 + 与同班的相对位置 + 关注信号。 */
    public Map<String, Object> monthStudentDetail(LoginUser login, Long studentId, String month, Long requestedClassId) {
        SysUser me = requireUser(login);
        requireScopeRole(me, null, "非职责岗位访问学生月度请假");
        denyPersonalScope(me, "SCOPE_STUDENT_VIEW", studentId, "学院领导越权访问学生月度请假");
        if (studentId == null) {
            throw new BusinessException(400, "缺少学生标识");
        }
        LocalDate first = parseMonth(month);
        LocalDateTime from = first.atStartOfDay();
        LocalDateTime to = first.plusMonths(1).atStartOfDay();

        Set<Long> visible = visibleClassIds(me);
        SysUser student = userMapper.selectById(studentId);
        Long classId = classIdOf(student, requestedClassId == null ? visible
                : (visible.contains(requestedClassId) ? Set.of(requestedClassId) : Set.of()));
        if (classId == null) {
            audit(me, "SCOPE_STUDENT_VIEW", studentId, "DENIED", "越权访问学生月度请假");
            throw new BusinessException(403, "无权查看该学生的请假记录");
        }

        List<Map<String, Object>> items = scopeMapper.monthLeavesOfStudent(studentId, classId, from, to);
        Map<Long, Map<String, Object>> agg =
                indexBy(scopeMapper.monthByStudent(List.of(classId), from, to), "studentId");
        List<SysUser> classmates = userMapper.selectBatchIds(scopeMapper.selectStudentUserIdsByClass(classId));
        Set<Long> activeIds = classmates.stream()
                .filter(peer -> peer.getEnabled() == null || peer.getEnabled() != 0)
                .map(SysUser::getId).collect(java.util.stream.Collectors.toSet());
        AttentionRules.Baseline peerBaseline = peerBaselineOf(agg, activeIds, studentId);
        Map<String, Object> mine = agg.getOrDefault(studentId, Map.of());
        int times = intOf(mine.get("times"));
        double days = dblOf(mine.get("days"));

        Map<String, Integer> mix = new LinkedHashMap<>();
        int maxDaysCnt = 0;
        String topType = null;
        for (Map<String, Object> item : items) {
            String status = String.valueOf(item.get("status"));
            if (!VALID_STATUS.contains(status)) {
                continue;
            }
            mix.merge(String.valueOf(item.get("typeName")), 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : mix.entrySet()) {
            if (e.getValue() > maxDaysCnt) {
                topType = e.getKey();
                maxDaysCnt = e.getValue();
            }
        }
        List<AttentionRules.Signal> signals = AttentionRules.evaluate(
                times, days, dblOf(mine.get("maxDays")),
                intOf(mine.get("bridgeCount")), intOf(mine.get("shortCount")),
                topType, maxDaysCnt, peerBaseline, "本月",
                reasonVisible(me));

        OrgClass org = classMapper.selectById(classId);
        long classStudents = studentCountByClass(List.of(classId)).getOrDefault(classId, 0L);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("month", first.toString().substring(0, 7));
        Map<String, Object> who = new LinkedHashMap<>();
        who.put("studentId", studentId);
        who.put("name", student == null ? "" : nvl(student.getRealName()));
        who.put("studentNo", student == null ? "" : nvl(student.getStudentNo()));
        who.put("classId", classId);
        who.put("className", org == null ? "" : nvl(org.getName()));
        who.put("collegeName", org == null || org.getCollegeId() == null ? "" : nvl(nameOfCollege(org.getCollegeId())));
        data.put("student", who);

        Map<String, Object> sum = new LinkedHashMap<>();
        sum.put("times", times);
        sum.put("days", round1(days));
        sum.put("periods", intOf(mine.get("periods")));
        sum.put("pending", intOf(mine.get("pending")));
        sum.put("maxDays", round1(dblOf(mine.get("maxDays"))));
        data.put("summary", sum);

        // 分析口径单独授权：考勤岗只拿到"本人记录 + 状态/时间 + 班级导航计数"，
        // 不给同班均值、名次、关注信号，避免考勤台账被当成研判工具使用。
        if (analysisVisible(me)) {
            Map<String, Object> base = new LinkedHashMap<>();
            base.put("classStudents", classStudents);
            // 同班均值与关注信号同口径：只取本月有有效请假的同学，且不含该生本身，
            // 否则"自己给自己抬均值"，看的人无法判断"比同学多多少"。
            base.put("peerCount", peerBaseline.peers());
            base.put("avgTimes", round1(peerBaseline.avgTimes()));
            base.put("avgDays", round1(peerBaseline.avgDays()));
            Double avgPeriods = avgFieldOf(agg, activeIds, studentId, "periods");
            base.put("avgPeriods", avgPeriods == null ? null : round1(avgPeriods));
            base.put("p75Days", round1(peerBaseline.p75Days()));
            // 全班位置（并列名次）：分母含没请过假的同学，老师问的是"在班里排第几"，不是"在请假的人里排第几"
            base.put("rankTimes", positionOf(agg, activeIds, studentId, "times"));
            base.put("rankDays", positionOf(agg, activeIds, studentId, "days"));
            base.put("rankPeriods", positionOf(agg, activeIds, studentId, "periods"));
            data.put("baseline", base);
            data.put("signals", signals);
            data.put("attention", AttentionRules.levelOf(signals));
        } else {
            data.put("baseline", null);
            data.put("signals", List.of());
            data.put("attention", null);
            data.put("analysisHidden", true);
        }
        data.put("items", items);
        return data;
    }

    /** 月度台账导出：与页面同口径、同层级，避免"看到的和导出的不一样"。 */
    public String monthCsv(LoginUser login, String month, Long collegeId, Long majorId, Long classId) {
        SysUser me = requireUser(login);
        // 考勤岗不提供"导出本层全部"：批量导出等于把全班/全院校数据带走，
        // 需要报表时另立需求单独授权，不默认继承台账的读权限。
        if (!analysisVisible(me)) {
            audit(me, "SCOPE_MONTH_EXPORT", classId, "DENIED", "考勤岗导出月度台账被拒绝");
            throw new BusinessException(403, "本岗位不提供台账导出：需要统计报表请另立需求授权");
        }
        Map<String, Object> ledger = monthLedger(login, month, collegeId, majorId, classId, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) ledger.get("rows");
        String level = String.valueOf(ledger.get("level"));
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) ledger.get("summary");

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append(csvRow("月份", String.valueOf(ledger.get("month")),
                "范围", scopeLabel(ledger), "层级", levelLabel(level)));
        sb.append(csvRow("在册人数", String.valueOf(summary.get("studentCount")),
                "请假人次", String.valueOf(summary.get("times")),
                "请假天数", String.valueOf(summary.get("days")),
                "待审", String.valueOf(summary.get("pending")),
                "当前在假", String.valueOf(summary.get("onLeave"))));
        sb.append("\r\n");

        if ("STUDENT".equals(level)) {
            sb.append(csvRow("学生", "学号", "班级", "请假次数", "请假天数", "请假节数", "单次最长",
                    "待审", "最近一次", "最近假别", "关注信号"));
            for (Map<String, Object> r : rows) {
                sb.append(csvRow(nvl(str(r.get("name"))), nvl(str(r.get("studentNo"))),
                        nvl(str(r.get("className"))), str(r.get("times")), str(r.get("days")),
                        str(r.get("periods")), str(r.get("maxDays")), str(r.get("pending")),
                        dateOnly(r.get("lastStart")), nvl(str(r.get("lastType"))), signalText(r)));
            }
        } else {
            sb.append(csvRow("范围", "班级数", "在册人数", "请假人次", "请假天数", "请假节数",
                    "请假率", "人均天数", "当前在假", "待审", "单次最长"));
            for (Map<String, Object> r : rows) {
                sb.append(csvRow(nvl(str(r.get("name"))), str(r.get("classCount")),
                        str(r.get("studentCount")), str(r.get("times")), str(r.get("days")),
                        str(r.get("periods")), rateText(r.get("leaveRate")), str(r.get("avgDays")),
                        str(r.get("onLeave")), str(r.get("pending")), str(r.get("maxDays"))));
            }
        }
        audit(me, "LEAVE_EXPORT", classId, "SUCCESS", "导出月度考勤台账");
        return sb.toString();
    }

    // ---------- 月度台账工具 ----------

    /** 按入参收窄可见班级；越权 id 直接拒绝而不是静默返回空，避免"看不到数据"被误认为"没有数据"。 */
    private List<OrgClass> narrow(Set<Long> visible, Long collegeId, Long majorId, Long classId, SysUser me) {
        List<OrgClass> scope = enabledClasses(visible);
        if (classId != null) {
            if (!visible.contains(classId)) {
                audit(me, "SCOPE_MONTH_VIEW", classId, "DENIED", "越权访问班级月度台账");
                throw new BusinessException(403, "无权查看该班级的月度台账");
            }
            scope.removeIf(c -> !c.getId().equals(classId));
        } else if (majorId != null) {
            scope.removeIf(c -> !majorId.equals(c.getMajorId()));
        } else if (collegeId != null) {
            scope.removeIf(c -> !collegeId.equals(c.getCollegeId()));
        }
        return scope;
    }

    private Long classIdOf(SysUser student, Set<Long> visible) {
        if (student == null || visible.isEmpty()) {
            return null;
        }
        for (Map<String, Object> row : scopeMapper.selectStudentUserIdsByClasses(new ArrayList<>(visible))) {
            Long sid = number(row.get("userId"));
            Long cid = number(row.get("classId"));
            if (sid != null && sid.equals(student.getId())) {
                return cid;
            }
        }
        return null;
    }

    private AttentionRules.Baseline peerBaselineOf(Map<Long, Map<String, Object>> agg, Set<Long> activeIds,
                                                   Long studentId) {
        return baselineOf(agg.entrySet().stream()
                .filter(entry -> !studentId.equals(entry.getKey()) && activeIds.contains(entry.getKey()))
                .map(Map.Entry::getValue).toList());
    }

    /** 班级基线：只取区间内有有效请假记录的同学。 */
    private AttentionRules.Baseline baselineOf(java.util.Collection<Map<String, Object>> rows) {
        List<Double> days = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            int t = intOf(r.get("times"));
            if (t <= 0) {
                continue;
            }
            times.add(t);
            days.add(dblOf(r.get("days")));
        }
        if (times.isEmpty()) {
            return new AttentionRules.Baseline(0, 0, 0, 0);
        }
        double avgTimes = times.stream().mapToInt(Integer::intValue).average().orElse(0);
        double avgDays = days.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        List<Double> sorted = new ArrayList<>(days);
        sorted.sort(Double::compare);
        int idx = (int) Math.ceil(sorted.size() * 0.75) - 1;
        double p75 = sorted.get(Math.max(0, Math.min(sorted.size() - 1, idx)));
        return new AttentionRules.Baseline(avgTimes, avgDays, p75, times.size());
    }

    /**
     * 同班均值：只统计区间内有有效请假、且不含该生本人的同学，与关注信号的基线同口径。
     *
     * @return 无可比同学时返回 null，前端据此显示"—"而不是 0（0 会被误读成"班里都没请假"）
     */
    private Double avgFieldOf(Map<Long, Map<String, Object>> agg, Set<Long> activeIds,
                              Long excludeId, String field) {
        double sum = 0;
        int n = 0;
        for (Long id : activeIds) {
            if (id.equals(excludeId)) {
                continue;
            }
            Map<String, Object> row = agg.get(id);
            if (row == null || intOf(row.get("times")) <= 0) {
                continue;
            }
            sum += dblOf(row.get(field));
            n++;
        }
        return n == 0 ? null : sum / n;
    }

    /**
     * 全班位置：并列名次 = 1 + 严格高于该生的人数，同时给出并列人数与全班人数。
     *
     * <p>分母包含没请过假的同学（按 0 计），否则"全班 12 人里排第 1"与"7 个请过假的人里排第 1"
     * 会被读成同一件事，而老师要判断的恰是前者。
     */
    private Map<String, Object> positionOf(Map<Long, Map<String, Object>> agg, Set<Long> activeIds,
                                           Long studentId, String field) {
        double mine = dblOf(agg.getOrDefault(studentId, Map.of()).get(field));
        int greater = 0;
        int tied = 1;
        int total = 1;
        for (Long id : activeIds) {
            if (id.equals(studentId)) {
                continue;
            }
            double v = dblOf(agg.getOrDefault(id, Map.of()).get(field));
            if (v - mine > 0.001) {
                greater++;
            } else if (Math.abs(v - mine) <= 0.001) {
                tied++;
            }
            total++;
        }
        Map<String, Object> pos = new LinkedHashMap<>();
        pos.put("rank", greater + 1);
        pos.put("tied", tied);
        pos.put("total", total);
        return pos;
    }

    private Map<String, Object> monthSummaryOf(long studentCount, long times, double days, long periods,
                                               long pending, long leavers, long onLeave, long high,
                                               long classCount) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("studentCount", studentCount);
        m.put("times", times);
        m.put("days", round1(days));
        m.put("periods", periods);
        m.put("pending", pending);
        m.put("leavers", leavers);
        m.put("onLeave", onLeave);
        m.put("highAttention", high);
        m.put("classCount", classCount);
        m.put("leaveRate", studentCount > 0 ? round3(times * 1.0 / studentCount) : null);
        m.put("avgDays", studentCount > 0 ? round1(days / studentCount) : null);
        return m;
    }

    private long countSignals(List<Map<String, Object>> rows, String level) {
        return rows.stream().filter(r -> level.equals(r.get("attention"))).count();
    }

    private long total(Map<Long, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private long sum(Map<Long, Map<String, Object>> agg, String key) {
        long s = 0;
        for (Map<String, Object> m : agg.values()) {
            s += intOf(m.get(key));
        }
        return s;
    }

    /** 天数带小数（半天折算），单独求和避免被 intOf 截断。 */
    private double sumDays(Map<Long, Map<String, Object>> agg) {
        double s = 0;
        for (Map<String, Object> m : agg.values()) {
            s += dblOf(m.get("days"));
        }
        return s;
    }

    private Map<Long, Map<String, Object>> indexBy(List<Map<String, Object>> rows, String key) {
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long k = number(row.get(key));
            if (k != null) {
                out.put(k, row);
            }
        }
        return out;
    }

    private String scopeLabel(Map<String, Object> ledger) {
        @SuppressWarnings("unchecked")
        Map<String, Object> scope = (Map<String, Object>) ledger.get("scope");
        if (scope.get("classId") != null) {
            return nvl(str(scope.get("className")));
        }
        if (scope.get("majorId") != null) {
            return nvl(str(scope.get("majorName")));
        }
        if (scope.get("collegeId") != null) {
            return nvl(str(scope.get("collegeName")));
        }
        return "全部可见范围";
    }

    private String levelLabel(String level) {
        return switch (level) {
            case "STUDENT" -> "学生";
            case "CLASS" -> "班级";
            case "MAJOR" -> "专业";
            default -> "学院";
        };
    }

    private String signalText(Map<String, Object> row) {
        Object sig = row.get("signals");
        if (!(sig instanceof List<?> list) || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object o : list) {
            if (o instanceof AttentionRules.Signal s) {
                if (sb.length() > 0) {
                    sb.append('；');
                }
                sb.append(s.label());
            }
        }
        return sb.toString();
    }

    private String rateText(Object v) {
        if (v == null) {
            return "";
        }
        return String.format("%.1f%%", dblOf(v) * 100);
    }

    private String dateOnly(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        return s.length() >= 10 ? s.substring(0, 10) : s;
    }

    private String csvRow(String... cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                line.append(',');
            }
            line.append(csvCell(cells[i]));
        }
        return line.append("\r\n").toString();
    }

    private String csvCell(String raw) {
        String v = raw == null ? "" : raw.replace("\t", " ").replace("\n", " ").replace("\r", " ");
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0) {
            return '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }

    private int intOf(Object v) {
        return v instanceof Number n ? n.intValue() : 0;
    }

    private long longOf(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private double dblOf(Object v) {
        return v instanceof Number n ? n.doubleValue() : 0d;
    }

    private long addLong(Object a, Object b) {
        return longOf(a) + longOf(b);
    }

    private double addDbl(Object a, Object b) {
        return dblOf(a) + dblOf(b);
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    // ============================ 工具 ============================

    private List<OrgClass> enabledClasses(Set<Long> classIds) {
        List<OrgClass> out = new ArrayList<>();
        if (classIds.isEmpty()) {
            return out;
        }
        for (OrgClass c : classMapper.selectBatchIds(classIds)) {
            if (c != null && Integer.valueOf(1).equals(c.getEnabled())) {
                out.add(c);
            }
        }
        out.sort((a, b) -> {
            int c = Long.compare(
                    a.getCollegeId() == null ? 0 : a.getCollegeId(),
                    b.getCollegeId() == null ? 0 : b.getCollegeId());
            if (c != 0) {
                return c;
            }
            c = Long.compare(
                    a.getMajorId() == null ? 0 : a.getMajorId(),
                    b.getMajorId() == null ? 0 : b.getMajorId());
            return c != 0 ? c : Long.compare(a.getId(), b.getId());
        });
        return out;
    }

    private List<Long> allStudents(List<Long> classIds) {
        if (classIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : scopeMapper.selectStudentUserIdsByClasses(classIds)) {
            Long sid = number(row.get("userId"));
            if (sid != null && !ids.contains(sid)) {
                ids.add(sid);
            }
        }
        return ids;
    }

    private Map<Long, Long> studentCountByClass(List<Long> classIds) {
        Map<Long, Long> out = new LinkedHashMap<>();
        if (classIds.isEmpty()) {
            return out;
        }
        for (Map<String, Object> row : scopeMapper.selectStudentUserIdsByClasses(classIds)) {
            Long cid = number(row.get("classId"));
            Long sid = number(row.get("userId"));
            if (cid != null && sid != null) {
                out.merge(cid, 1L, Long::sum);
            }
        }
        return out;
    }

    private Map<Long, String> counselorNames(List<Long> classIds) {
        Map<Long, String> out = new LinkedHashMap<>();
        if (classIds.isEmpty()) {
            return out;
        }
        for (Map<String, Object> row : scopeMapper.selectCounselorsByClassIds(classIds)) {
            Long cid = number(row.get("classId"));
            if (cid != null) {
                out.put(cid, row.get("counselorName") == null ? null : String.valueOf(row.get("counselorName")));
            }
        }
        return out;
    }

    private String nameOfMajor(Long majorId) {
        OrgMajor m = majorMapper.selectById(majorId);
        return m == null ? null : m.getName();
    }

    private String nameOfCollege(Long collegeId) {
        OrgCollege c = collegeMapper.selectById(collegeId);
        return c == null ? null : c.getName();
    }

    private String nameOfClass(Long classId) {
        OrgClass c = classMapper.selectById(classId);
        return c == null ? null : c.getName();
    }

    private Map<Long, Long> countMap(List<Map<String, Object>> rows, String valueKey) {
        Map<Long, Long> out = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Long classId = number(row.get("classId"));
            Long count = row.get(valueKey) == null ? 0L : Long.valueOf(String.valueOf(row.get(valueKey)));
            if (classId != null) {
                out.put(classId, count);
            }
        }
        return out;
    }

    private Map<Long, Map<String, Object>> indexByStudent(List<Map<String, Object>> rows) {
        Map<Long, Map<String, Object>> out = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Long sid = number(row.get("studentId"));
            if (sid != null) {
                out.putIfAbsent(sid, row);
            }
        }
        return out;
    }

    private boolean contains(String value, String kw) {
        return value != null && value.toLowerCase().contains(kw);
    }

    private Long number(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    private void audit(SysUser me, String actionCode, Long targetId, String result, String note) {
        AuditLog log = new AuditLog();
        log.setOperatorId(me == null ? null : me.getId());
        log.setOperatorRoleCode(me == null ? null : me.getRoleCode());
        log.setActionCode(actionCode);
        log.setTargetType("CLASS");
        log.setTargetId(targetId);
        log.setResult(result);
        try {
            log.setDetailJson(objectMapper.writeValueAsString(Map.of("note", note)));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }
}
