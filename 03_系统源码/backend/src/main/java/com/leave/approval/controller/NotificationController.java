package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.NotificationService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 站内通知：列表、未读数、标记已读。所有查询都只针对当前登录用户。 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final UserContext userContext;

    public NotificationController(NotificationService notificationService, UserContext userContext) {
        this.notificationService = notificationService;
        this.userContext = userContext;
    }

    @GetMapping
    public Result<Map<String, Object>> list(@RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer pageSize,
                                            @RequestParam(required = false) String readState,
                                            @RequestParam(required = false) String type) {
        return Result.ok(notificationService.list(userContext.current(), page, pageSize, readState, type));
    }

    @GetMapping("/unread-count")
    public Result<Long> unread() {
        return Result.ok(notificationService.unreadCount(userContext.current()));
    }

    @PostMapping("/{id}/read")
    public Result<Void> read(@PathVariable Long id) {
        notificationService.markRead(userContext.current(), id);
        return Result.ok();
    }

    @PostMapping("/read-all")
    public Result<Void> readAll() {
        notificationService.markAllRead(userContext.current());
        return Result.ok();
    }
}
