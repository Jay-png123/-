package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.Course;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.CourseMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任课教师视角：按自己的课程查看「今天这堂课谁请假了」。
 *
 * <p>教师不需要知道请假审批细节，只需要知道本班在这门课的上课日有哪些学生不在。
 * 数据范围由课程表本身决定（course.teacher_id = 当前教师），不额外授予查询权限。
 */
@Service
public class TeacherService {

    private final CourseMapper courseMapper;
    private final SysUserMapper userMapper;
    private final OrgClassMapper classMapper;
    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final com.leave.approval.mapper.UserClassScopeMapper classScopeMapper;
    private final DataScopeService scopeService;
    private final Clock clock;

    public TeacherService(CourseMapper courseMapper, SysUserMapper userMapper, OrgClassMapper classMapper,
                          LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                          com.leave.approval.mapper.UserClassScopeMapper classScopeMapper, DataScopeService scopeService, Clock clock) {
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.classScopeMapper = classScopeMapper;
        this.scopeService = scopeService;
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

    /** 某天该教师的所有课程，以及每门课当天请假的学生。 */
    public Map<String, Object> schedule(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        LocalDate date = parseDate(dateStr);
        int weekday = date.getDayOfWeek().getValue();

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, me.getId())
                .eq(Course::getEnabled, 1)
                .orderByAsc(Course::getStartPeriod));

        List<Map<String, Object>> items = new ArrayList<>();
        for (Course c : courses) {
            OrgClass org = classMapper.selectById(c.getClassId());
            // sys_user 不再保存 class_id，学生的班级来自 user_class_scope
            List<Long> classUserIds = classScopeMapper.selectUserIdsByClass(c.getClassId());
            List<SysUser> students = classUserIds.isEmpty() ? List.of()
                    : userMapper.selectBatchIds(classUserIds).stream()
                    .filter(u -> u.getEnabled() != null && u.getEnabled() == 1)
                    .toList();
            List<Long> ids = students.stream().map(SysUser::getId).toList();
            Map<Long, Map<String, Object>> leaves = leavesOn(date, ids);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("courseId", c.getId());
            item.put("code", c.getCode());
            item.put("name", c.getName());
            item.put("className", org == null ? null : org.getName());
            item.put("weekday", c.getWeekday());
            item.put("startPeriod", c.getStartPeriod());
            item.put("endPeriod", c.getEndPeriod());
            item.put("periods", Math.max(1, c.getEndPeriod() - c.getStartPeriod() + 1));
            item.put("studentCount", students.size());
            boolean meetsToday = c.getWeekday() != null && c.getWeekday() == weekday;
            item.put("meetsToday", meetsToday);

            List<Map<String, Object>> leaving = new ArrayList<>();
            if (meetsToday) {
                // 只有当天真的上这门课，才列出请假名单，避免把"这门课今天不上"的干扰信息混进来
                for (SysUser s : students) {
                    Map<String, Object> info = leaves.get(s.getId());
                    if (info == null) {
                        continue;
                    }
                    Map<String, Object> row = new LinkedHashMap<>(info);
                    row.put("studentId", s.getId());
                    row.put("studentName", s.getRealName());
                    row.put("studentNo", s.getStudentNo());
                    leaving.add(row);
                }
            }
            item.put("leavingStudents", leaving);
            items.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("weekday", weekday);
        data.put("courses", items);
        return data;
    }

    /** 取指定学生在某天的已批准请假信息（同一学生只取一条）。 */
    private Map<Long, Map<String, Object>> leavesOn(LocalDate date, List<Long> studentIds) {
        Map<Long, Map<String, Object>> result = new HashMap<>();
        if (studentIds.isEmpty()) {
            return result;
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
            if (date.isBefore(rev.getStartTime().toLocalDate()) || date.isAfter(rev.getEndTime().toLocalDate())) {
                continue;
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("requestNo", r.getRequestNo());
            info.put("typeName", rev.getLeaveTypeNameSnapshot());
            info.put("startTime", rev.getStartTime());
            info.put("endTime", rev.getEndTime());
            info.put("days", rev.getDurationDays());
            info.put("status", r.getStatus());
            result.putIfAbsent(r.getStudentId(), info);
        }
        return result;
    }
}
