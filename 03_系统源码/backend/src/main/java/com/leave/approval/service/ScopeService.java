package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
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
            Set.of("COUNSELOR", "ATTENDANCE", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE", "ADMIN");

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
                row.put("requestId", pend.get("requestId"));
                row.put("requestNo", pend.get("requestNo"));
            }
            rows.add(row);
        }

        long total = studentCount.values().stream().mapToLong(Long::longValue).sum();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("scopeLevel", scopeService.scopeLevel(me.getId()));
        data.put("viewLevel", scopeService.viewLevel(me.getId()));
        data.put("scope", scopeInfo(collegeId, majorId, classId));
        data.put("students", rows);
        data.put("summary", summaryOf(total, onLeaveTotal, pendingTotal, rows.size(), scope.size()));
        return data;
    }

    /**
     * 个人视角：某个学生本人的请假记录。
     *
     * <p>对象级守卫：学生必须落在授权范围内，否则 403 并写审计 DENIED。
     */
    public Map<String, Object> studentLeaves(LoginUser login, Long studentId, Integer limitParam) {
        SysUser me = requireUser(login);
        requireScopeRole(me, null, "非职责岗位访问学生请假记录");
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
