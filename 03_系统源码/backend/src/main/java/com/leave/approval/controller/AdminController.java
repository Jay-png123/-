package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.AdminService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 管理端查询接口：待归档申请与审计日志。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final UserContext userContext;

    public AdminController(AdminService adminService, UserContext userContext) {
        this.adminService = adminService;
        this.userContext = userContext;
    }

    /** 待归档（已销假）申请列表。 */
    @GetMapping("/archivable")
    public Result<Map<String, Object>> archivable(@RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer pageSize) {
        return Result.ok(adminService.listArchivable(userContext.current(), page, pageSize));
    }

    /** 审计日志分页查询。 */
    @GetMapping("/audit-logs")
    public Result<Map<String, Object>> auditLogs(@RequestParam(required = false) Integer page,
                                                 @RequestParam(required = false) Integer pageSize,
                                                 @RequestParam(required = false) String action) {
        return Result.ok(adminService.listAuditLogs(userContext.current(), page, pageSize, action));
    }

    /** 审计动作前缀选项。 */
    @GetMapping("/audit-actions")
    public Result<List<String>> auditActions() {
        return Result.ok(adminService.auditActionOptions());
    }
}
