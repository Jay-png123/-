package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.AdminService;
import com.leave.approval.service.DataScopeService;
import com.leave.approval.service.LeaveService;
import com.leave.approval.service.NotificationService;
import com.leave.approval.service.TeacherService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 侧边菜单的红点计数：一次请求返回当前用户关心的全部待办数量。
 *
 * <p>只返回与角色相关的数字，其他角色返回 0；前端每 60 秒轮询一次即可，
 * 不必分别调用三个列表接口。
 */
@RestController
@RequestMapping("/api/badges")
public class BadgeController {

    private final LeaveService leaveService;
    private final AdminService adminService;
    private final NotificationService notificationService;
    private final TeacherService teacherService;
    private final DataScopeService scopeService;
    private final UserContext userContext;

    public BadgeController(LeaveService leaveService, AdminService adminService,
                           NotificationService notificationService, TeacherService teacherService,
                           DataScopeService scopeService, UserContext userContext) {
        this.leaveService = leaveService;
        this.adminService = adminService;
        this.notificationService = notificationService;
        this.teacherService = teacherService;
        this.scopeService = scopeService;
        this.userContext = userContext;
    }

    @GetMapping
    public Result<Map<String, Object>> badges() {
        LoginUser login = userContext.current();
        Map<String, Object> data = new LinkedHashMap<>();
        int pending = 0;
        int checkIn = 0;
        int overdue = 0;
        int archivable = 0;
        int notifications = 0;
        int teacherCourses = 0;
        int teacherTodayLeaving = 0;
        try {
            pending = ((Number) leaveService.pendingForTeacher(login, 1, 1000).getOrDefault("total", 0)).intValue();
        } catch (Exception ignored) {
            // 学生没有审批待办；这里吞掉异常，不影响其他计数
        }
        try {
            Map<String, Object> check = leaveService.checkInPending(login, 1, 1);
            checkIn = ((Number) check.getOrDefault("total", 0)).intValue();
        } catch (Exception ignored) {
            // 非辅导员角色
        }
        try {
            Map<String, Object> late = leaveService.checkInOverdue(login, 1, 1);
            overdue = ((Number) late.getOrDefault("total", 0)).intValue();
        } catch (Exception ignored) {
            // 非辅导员角色
        }
        try {
            Map<String, Object> arch = adminService.listArchivable(login, 1, 1);
            archivable = ((Number) arch.getOrDefault("total", 0)).intValue();
        } catch (Exception ignored) {
            // 非管理员角色
        }
        try {
            notifications = (int) notificationService.unreadCount(login);
        } catch (Exception ignored) {
            // 通知表未迁移时不影响其他红点
        }
        try {
            if (scopeService.hasRole(login.getUserId(), "TEACHER")) {
                Map<String, Object> overview = teacherService.overview(login);
                teacherCourses = ((Number) overview.getOrDefault("courseCount", 0)).intValue();
                teacherTodayLeaving = ((Number) overview.getOrDefault("todayLeavingCount", 0)).intValue();
            }
        } catch (Exception ignored) {
            // 非任课教师或课表未配置时不影响其他计数
        }
        data.put("pending", pending);
        data.put("checkIn", checkIn);
        data.put("overdue", overdue);
        data.put("archivable", archivable);
        data.put("notifications", notifications);
        data.put("teacherCourses", teacherCourses);
        data.put("teacherTodayLeaving", teacherTodayLeaving);
        return Result.ok(data);
    }
}
