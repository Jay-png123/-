package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.config.TermCalendar;
import com.leave.approval.entity.AcademicSection;
import com.leave.approval.entity.Course;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.StudentCourse;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AcademicSectionMapper;
import com.leave.approval.mapper.CourseMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.StudentCourseMapper;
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
import java.util.List;
import java.util.Map;

/**
 * 任课教师视角：按自己的课程查看「这节课谁请假了」。
 *
 * <p>课程到学生的关系来自 student_course（选课），不假设一个班一张课表；
 * 只有请假时间与该课程当天的上课节次有重叠时，才出现在这门课的请假名单里。
 */
@Service
public class TeacherService {

    private final CourseMapper courseMapper;
    private final StudentCourseMapper studentCourseMapper;
    private final AcademicSectionMapper sectionMapper;
    private final SysUserMapper userMapper;
    private final OrgClassMapper classMapper;
    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final com.leave.approval.mapper.UserClassScopeMapper classScopeMapper;
    private final DataScopeService scopeService;
    private final TermCalendar termCalendar;
    private final Clock clock;
    private final AuditService auditService;

    public TeacherService(CourseMapper courseMapper, StudentCourseMapper studentCourseMapper,
                          AcademicSectionMapper sectionMapper, SysUserMapper userMapper,
                          OrgClassMapper classMapper, LeaveRequestMapper requestMapper,
                          LeaveRequestRevisionMapper revisionMapper,
                          com.leave.approval.mapper.UserClassScopeMapper classScopeMapper,
                          DataScopeService scopeService, TermCalendar termCalendar, Clock clock,
                          AuditService auditService) {
        this.courseMapper = courseMapper;
        this.studentCourseMapper = studentCourseMapper;
        this.sectionMapper = sectionMapper;
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.classScopeMapper = classScopeMapper;
        this.scopeService = scopeService;
        this.termCalendar = termCalendar;
        this.clock = clock;
        this.auditService = auditService;
    }

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }

    private void requireRole(SysUser me, String roleCode) {
        if (!scopeService.roleCodes(me.getId()).contains(roleCode)) {
            auditService.denied(me, "TEACHER_SCHEDULE_VIEW", "COURSE", null,
                    "非任课教师访问课程视图被拒绝", null);
            throw new BusinessException(403, "无权限访问任课教师视图");
        }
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

    /** 某天该教师的课程，以及每门课当天真正受影响的请假学生。 */
    public Map<String, Object> schedule(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        requireRole(me, "TEACHER");
        LocalDate date = parseDate(dateStr);
        int weekday = date.getDayOfWeek().getValue();
        int week = termCalendar.weekOf(date);

        Map<Integer, AcademicSection> sections = new HashMap<>();
        for (AcademicSection s : sectionMapper.selectList(null)) {
            sections.put(s.getPeriodNo(), s);
        }

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, me.getId())
                .eq(Course::getEnabled, 1)
                .orderByAsc(Course::getStartPeriod));

        List<Map<String, Object>> items = new ArrayList<>();
        for (Course c : courses) {
            boolean meetsToday = c.getWeekday() != null && c.getWeekday() == weekday
                    && matchesWeek(c, week);
            List<Long> studentIds = studentCourseMapper.selectList(new LambdaQueryWrapper<StudentCourse>()
                            .eq(StudentCourse::getCourseId, c.getId()))
                    .stream().map(StudentCourse::getStudentId).toList();
            List<SysUser> students = studentIds.isEmpty() ? List.of()
                    : userMapper.selectBatchIds(studentIds).stream()
                    .filter(u -> u.getEnabled() == null || u.getEnabled() == 1).toList();
            Map<Long, Long> classByStudent = new HashMap<>();
            if (!studentIds.isEmpty()) {
                for (Map<String, Object> row : classScopeMapper.selectClassIdsByUserIds(studentIds)) {
                    Long userId = number(row.get("userId"));
                    Long classId = number(row.get("classId"));
                    if (userId != null && classId != null) {
                        classByStudent.put(userId, classId);
                    }
                }
            }
            Map<Long, OrgClass> classesById = new HashMap<>();
            if (!classByStudent.isEmpty()) {
                for (OrgClass oc : classMapper.selectBatchIds(classByStudent.values())) {
                    classesById.put(oc.getId(), oc);
                }
            }

            Map<Long, Map<String, Object>> leaves = meetsToday
                    ? leavesOn(date, studentIds, sections, c) : Map.of();

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("courseId", c.getId());
            item.put("code", c.getCode());
            item.put("name", c.getName());
            item.put("className", classNameOf(c.getClassId()));
            item.put("classroom", c.getClassroom());
            item.put("weekday", c.getWeekday());
            item.put("startPeriod", c.getStartPeriod());
            item.put("endPeriod", c.getEndPeriod());
            item.put("periods", Math.max(1, c.getEndPeriod() - c.getStartPeriod() + 1));
            item.put("weeks", weekRange(c));
            item.put("parity", c.getParity());
            item.put("studentCount", students.size());
            item.put("meetsToday", meetsToday);

            List<Map<String, Object>> leaving = new ArrayList<>();
            for (SysUser s : students) {
                Map<String, Object> info = leaves.get(s.getId());
                if (info == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>(info);
                row.put("studentId", s.getId());
                row.put("studentName", s.getRealName());
                row.put("studentNo", s.getStudentNo());
                row.put("className", classNameOf(classByStudent.get(s.getId()), classesById));
                leaving.add(row);
            }
            item.put("leavingStudents", leaving);
            items.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("weekday", weekday);
        data.put("week", week);
        data.put("termStart", termCalendar.getTermStart().toString());
        data.put("courses", items);
        return data;
    }

    /**
     * 教师工作台概览：承担课程数、当天有课门数、当天课程请假学生人次。
     *
     * <p>复用 {@link #schedule} 的计算结果聚合，不另写一套课程/请假匹配逻辑，避免口径分叉。
     */
    public Map<String, Object> overview(LoginUser login) {
        Map<String, Object> schedule = schedule(login, null);
        List<?> courses = (List<?>) schedule.getOrDefault("courses", List.of());
        int courseCount = courses.size();
        int todayCourseCount = 0;
        int leavingCount = 0;
        for (Object o : courses) {
            if (!(o instanceof Map<?, ?> c)) {
                continue;
            }
            if (Boolean.TRUE.equals(c.get("meetsToday"))) {
                todayCourseCount++;
            }
            if (c.get("leavingStudents") instanceof List<?> leaving) {
                leavingCount += leaving.size();
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseCount", courseCount);
        out.put("todayCourseCount", todayCourseCount);
        out.put("todayLeavingCount", leavingCount);
        return out;
    }

    private String classNameOf(Long classId) {
        if (classId == null) {
            return null;
        }
        OrgClass org = classMapper.selectById(classId);
        return org == null ? null : org.getName();
    }

    private String classNameOf(Long classId, Map<Long, OrgClass> classesById) {
        if (classId == null) {
            return null;
        }
        OrgClass org = classesById.get(classId);
        return org == null ? null : org.getName();
    }

    private Long number(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    private String weekRange(Course c) {
        if (c.getStartWeek() == null && c.getEndWeek() == null) {
            return "";
        }
        String r = (c.getStartWeek() == null ? "" : c.getStartWeek()) + "-"
                + (c.getEndWeek() == null ? "" : c.getEndWeek()) + "周";
        if ("ODD".equalsIgnoreCase(c.getParity())) {
            r += "（单周）";
        } else if ("EVEN".equalsIgnoreCase(c.getParity())) {
            r += "（双周）";
        }
        return r;
    }

    private boolean matchesWeek(Course c, int week) {
        if (week < 1) {
            return false;
        }
        if (c.getStartWeek() != null && week < c.getStartWeek()) {
            return false;
        }
        if (c.getEndWeek() != null && week > c.getEndWeek()) {
            return false;
        }
        if ("ODD".equalsIgnoreCase(c.getParity()) && week % 2 == 0) {
            return false;
        }
        if ("EVEN".equalsIgnoreCase(c.getParity()) && week % 2 == 1) {
            return false;
        }
        return true;
    }

    /** 当天该课程时段内真正受影响的请假（按节次时间求交，不是整天一刀切）。 */
    private Map<Long, Map<String, Object>> leavesOn(LocalDate date, List<Long> studentIds,
                                                    Map<Integer, AcademicSection> sections, Course course) {
        Map<Long, Map<String, Object>> result = new HashMap<>();
        if (studentIds.isEmpty()) {
            return result;
        }
        LocalDateTime courseStart = null;
        LocalDateTime courseEnd = null;
        AcademicSection first = sections.get(course.getStartPeriod());
        AcademicSection last = sections.get(course.getEndPeriod());
        if (first != null && last != null) {
            courseStart = date.atTime(first.getStartTime());
            courseEnd = date.atTime(last.getEndTime());
        }

        List<LeaveRequest> requests = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStudentId, studentIds)
                .in(LeaveRequest::getStatus, List.of("APPROVED", "ON_LEAVE")));
        if (requests.isEmpty()) {
            return result;
        }
        List<Long> reqIds = requests.stream().map(LeaveRequest::getId).toList();
        List<LeaveRequestRevision> revisions = revisionMapper.selectList(
                new LambdaQueryWrapper<LeaveRequestRevision>()
                        .in(LeaveRequestRevision::getRequestId, reqIds));
        Map<Long, LeaveRequestRevision> current = new HashMap<>();
        for (LeaveRequest r : requests) {
            for (LeaveRequestRevision rev : revisions) {
                if (rev.getRequestId().equals(r.getId())
                        && rev.getRevisionNo().equals(r.getCurrentRevisionNo())) {
                    current.put(r.getId(), rev);
                }
            }
        }
        for (LeaveRequest r : requests) {
            LeaveRequestRevision rev = current.get(r.getId());
            if (rev == null) {
                continue;
            }
            if (courseStart != null && courseEnd != null
                    && !(rev.getStartTime().isBefore(courseEnd) && rev.getEndTime().isAfter(courseStart))) {
                continue;
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("requestNo", r.getRequestNo());
            info.put("typeName", rev.getLeaveTypeNameSnapshot());
            info.put("startTime", rev.getStartTime());
            info.put("endTime", rev.getEndTime());
            info.put("leaveDate", rev.getLeaveDate());
            info.put("periodSlot", rev.getPeriodSlot());
            // 任课教师只看到「状态 + 有效时间 + 假别」；去向、离校方式与请假原因不在履职字段内。
            info.put("days", rev.getDurationDays());
            info.put("status", r.getStatus());
            result.putIfAbsent(r.getStudentId(), info);
        }
        return result;
    }
}
