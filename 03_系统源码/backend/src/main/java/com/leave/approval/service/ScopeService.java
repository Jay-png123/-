package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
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
 * <p>可见班级 = 直接班级范围 ∪ 学院范围展开的全部班级；名册字段只给履职信息，
 * 不返回请假原因、去向、附件。越权访问具体班级写审计 DENIED。
 */
@Service
public class ScopeService {

    /** 可访问班级职责工作台的角色。 */
    private static final Set<String> SCOPE_ROLES =
            Set.of("COUNSELOR", "ATTENDANCE", "COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE", "ADMIN");

    private final SysUserMapper userMapper;
    private final OrgClassMapper classMapper;
    private final OrgCollegeMapper collegeMapper;
    private final ScopeMapper scopeMapper;
    private final AuditLogMapper auditLogMapper;
    private final DataScopeService scopeService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ScopeService(SysUserMapper userMapper, OrgClassMapper classMapper, OrgCollegeMapper collegeMapper,
                        ScopeMapper scopeMapper, AuditLogMapper auditLogMapper, DataScopeService scopeService,
                        ObjectMapper objectMapper, Clock clock) {
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.collegeMapper = collegeMapper;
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

    /** 当前账号可见的班级 ID 集合：直接班级范围 + 学院范围展开的班级。 */
    public Set<Long> visibleClassIds(SysUser me) {
        Set<Long> ids = new LinkedHashSet<>(scopeService.classIds(me.getId()));
        for (Long collegeId : scopeService.collegeIds(me.getId())) {
            for (OrgClass c : classMapper.selectList(new LambdaQueryWrapper<OrgClass>()
                    .eq(OrgClass::getCollegeId, collegeId)
                    .eq(OrgClass::getEnabled, 1))) {
                ids.add(c.getId());
            }
        }
        return ids;
    }

    /** 班级工作台列表：在册人数、当日在假、待审批。 */
    public Map<String, Object> listClasses(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        if (!scopeService.roleCodes(me.getId()).stream().anyMatch(SCOPE_ROLES::contains)) {
            throw new BusinessException(403, "无权限访问班级工作台");
        }
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        Set<Long> classIds = visibleClassIds(me);
        Map<Long, Long> onLeave = countMap(scopeMapper.countOnLeaveByClasses(new ArrayList<>(classIds), dayStart, dayEnd), "onLeave");
        Map<Long, Long> pending = countMap(scopeMapper.countPendingByClasses(new ArrayList<>(classIds)), "pending");

        List<Map<String, Object>> items = new ArrayList<>();
        for (Long classId : classIds) {
            OrgClass c = classMapper.selectById(classId);
            if (c == null) {
                continue;
            }
            OrgCollege college = c.getCollegeId() == null ? null : collegeMapper.selectById(c.getCollegeId());
            List<Long> studentIds = scopeMapper.selectStudentUserIdsByClass(classId);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("classId", c.getId());
            m.put("name", c.getName());
            m.put("grade", c.getGrade());
            m.put("collegeName", college == null ? null : college.getName());
            m.put("studentCount", studentIds.size());
            m.put("onLeaveCount", onLeave.getOrDefault(classId, 0L).intValue());
            m.put("pendingCount", pending.getOrDefault(classId, 0L).intValue());
            items.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("items", items);
        data.put("total", items.size());
        return data;
    }

    /** 班级名册：对象级守卫，越权记审计 DENIED；只返回履职字段。 */
    public Map<String, Object> classStudents(LoginUser login, Long classId, String dateStr, String keyword) {
        SysUser me = requireUser(login);
        if (!scopeService.roleCodes(me.getId()).stream().anyMatch(SCOPE_ROLES::contains)) {
            throw new BusinessException(403, "无权限访问班级名册");
        }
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

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("class", classInfo);
        data.put("summary", summary);
        data.put("students", rows);
        return data;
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
