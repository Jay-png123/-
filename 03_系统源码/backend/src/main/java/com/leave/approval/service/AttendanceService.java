package com.leave.approval.service;

import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AttendanceMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.OrgMajorMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.ScopeMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 考勤人员视角：班级总览 + 班级当天名单。
 *
 * <p>可见班级 = 直接班级范围 ∪ 学院范围展开的全部班级；只返回履职字段，
 * 不返回请假原因、审批意见或附件。
 */
@Service
public class AttendanceService {

    private final AttendanceMapper attendanceMapper;
    private final SysUserMapper userMapper;
    private final DataScopeService scopeService;
    private final ScopeService scopeServiceBoard;
    private final OrgClassMapper classMapper;
    private final OrgCollegeMapper collegeMapper;
    private final OrgMajorMapper majorMapper;
    private final ScopeMapper scopeMapper;
    private final Clock clock;
    private final AuditService auditService;

    public AttendanceService(AttendanceMapper attendanceMapper, SysUserMapper userMapper,
                             DataScopeService scopeService, ScopeService scopeServiceBoard,
                             OrgClassMapper classMapper, OrgCollegeMapper collegeMapper,
                             OrgMajorMapper majorMapper, ScopeMapper scopeMapper, Clock clock,
                             AuditService auditService) {
        this.attendanceMapper = attendanceMapper;
        this.userMapper = userMapper;
        this.scopeService = scopeService;
        this.scopeServiceBoard = scopeServiceBoard;
        this.classMapper = classMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.scopeMapper = scopeMapper;
        this.clock = clock;
        this.auditService = auditService;
    }

    /** 筛选条件：可见范围内出现过的学院、专业、年级。 */
    public Map<String, Object> filters(LoginUser login) {
        SysUser me = requireAttendance(login);
        List<OrgClass> classes = visibleClasses(me);

        Map<Long, OrgMajor> majors = new LinkedHashMap<>();
        Map<Long, OrgCollege> colleges = new LinkedHashMap<>();
        Set<String> grades = new LinkedHashSet<>();
        for (OrgClass c : classes) {
            if (c.getMajorId() != null) {
                OrgMajor major = majorMapper.selectById(c.getMajorId());
                if (major != null) {
                    majors.putIfAbsent(major.getId(), major);
                }
            }
            if (c.getCollegeId() != null) {
                OrgCollege college = collegeMapper.selectById(c.getCollegeId());
                if (college != null) {
                    colleges.putIfAbsent(college.getId(), college);
                }
            }
            if (c.getGrade() != null && !c.getGrade().isBlank()) {
                grades.add(c.getGrade());
            }
        }

        List<Map<String, Object>> majorItems = new ArrayList<>();
        for (OrgMajor m : majors.values()) {
            OrgCollege college = m.getCollegeId() == null ? null : collegeMapper.selectById(m.getCollegeId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("majorId", m.getId());
            item.put("name", m.getName());
            item.put("collegeId", m.getCollegeId());
            item.put("collegeName", college == null ? null : college.getName());
            majorItems.add(item);
        }

        List<Map<String, Object>> collegeItems = new ArrayList<>();
        for (OrgCollege c : colleges.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("collegeId", c.getId());
            item.put("name", c.getName());
            collegeItems.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("majors", majorItems);
        data.put("grades", new ArrayList<>(grades));
        data.put("colleges", collegeItems);
        return data;
    }

    /** 班级总览：在册人数、当日在假、待审批；支持学院/专业/年级/关键字过滤。 */
    public Map<String, Object> classes(LoginUser login, Long collegeId, Long majorId, String grade,
                                       String keyword, String dateStr) {
        SysUser me = requireAttendance(login);
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        List<OrgClass> classes = visibleClasses(me);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();

        List<OrgClass> filtered = new ArrayList<>();
        for (OrgClass c : classes) {
            if (collegeId != null && !collegeId.equals(c.getCollegeId())) continue;
            if (majorId != null && !majorId.equals(c.getMajorId())) continue;
            if (grade != null && !grade.isBlank() && !grade.equals(c.getGrade())) continue;
            if (!kw.isEmpty() && !contains(c.getName(), kw)) continue;
            filtered.add(c);
        }

        List<Long> classIds = filtered.stream().map(OrgClass::getId).toList();
        Map<Long, Long> onLeave = countMap(scopeMapper.countOnLeaveByClasses(classIds, dayStart, dayEnd), "onLeave");
        Map<Long, Long> pending = countMap(scopeMapper.countPendingByClasses(classIds), "pending");

        List<Map<String, Object>> items = new ArrayList<>();
        for (OrgClass c : filtered) {
            OrgCollege college = c.getCollegeId() == null ? null : collegeMapper.selectById(c.getCollegeId());
            OrgMajor major = c.getMajorId() == null ? null : majorMapper.selectById(c.getMajorId());
            int studentCount = scopeMapper.selectStudentUserIdsByClass(c.getId()).size();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("classId", c.getId());
            m.put("name", c.getName());
            m.put("grade", c.getGrade());
            m.put("majorId", c.getMajorId());
            m.put("majorName", major == null ? null : major.getName());
            m.put("collegeName", college == null ? null : college.getName());
            m.put("studentCount", studentCount);
            m.put("onLeaveCount", onLeave.getOrDefault(c.getId(), 0L).intValue());
            m.put("pendingCount", pending.getOrDefault(c.getId(), 0L).intValue());
            items.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("items", items);
        data.put("total", items.size());
        return data;
    }

    /** 当天请假明细（保留旧接口：按可见班级返回履职记录）。 */
    public Map<String, Object> leaves(LoginUser login, String dateStr) {
        SysUser me = requireAttendance(login);
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        List<Long> classIds = new ArrayList<>(scopeServiceBoard.visibleClassIds(me));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        if (classIds.isEmpty()) {
            data.put("items", List.of());
            data.put("total", 0);
            return data;
        }
        List<Map<String, Object>> items = attendanceMapper.selectByClasses(classIds, dayStart, dayEnd);
        data.put("items", items);
        data.put("total", items.size());
        return data;
    }

    private List<OrgClass> visibleClasses(SysUser me) {
        Set<Long> classIds = scopeServiceBoard.visibleClassIds(me);
        List<OrgClass> out = new ArrayList<>();
        for (Long id : classIds) {
            OrgClass c = classMapper.selectById(id);
            if (c != null && Integer.valueOf(1).equals(c.getEnabled())) {
                out.add(c);
            }
        }
        return out;
    }

    private Map<Long, Long> countMap(List<Map<String, Object>> rows, String valueKey) {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object cid = row.get("classId");
            if (cid instanceof Number n) {
                Object v = row.get(valueKey);
                out.put(n.longValue(), v == null ? 0L : Long.valueOf(String.valueOf(v)));
            }
        }
        return out;
    }

    private boolean contains(String value, String kw) {
        return value != null && value.toLowerCase().contains(kw);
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

    private SysUser requireAttendance(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        SysUser enriched = scopeService.enrich(me);
        if (!scopeService.hasRole(me.getId(), "ATTENDANCE")) {
            auditService.denied(me, "ATTENDANCE_QUERY", "ATTENDANCE", null,
                    "非考勤岗位访问考勤查询被拒绝", null);
            throw new BusinessException(403, "仅考勤人员可访问该查询");
        }
        return enriched;
    }

}
