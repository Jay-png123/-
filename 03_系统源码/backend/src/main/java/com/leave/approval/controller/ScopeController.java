package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.ScopeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 职责工作台：班级列表与班级名册（对象级授权 + 审计）。 */
@RestController
@RequestMapping("/api/scope")
public class ScopeController {

    private final ScopeService scopeService;
    private final UserContext userContext;

    public ScopeController(ScopeService scopeService, UserContext userContext) {
        this.scopeService = scopeService;
        this.userContext = userContext;
    }

    /** 当前账号可见的班级列表（在册/在假/待审计数）。 */
    @GetMapping("/classes")
    public Result<Map<String, Object>> classes(@RequestParam(required = false) String date) {
        return Result.ok(scopeService.listClasses(userContext.current(), date));
    }

    /** 班级名册：学生状态与履职字段，不含原因/去向/附件。 */
    @GetMapping("/classes/{classId}/students")
    public Result<Map<String, Object>> classStudents(@PathVariable Long classId,
                                                     @RequestParam(required = false) String date,
                                                     @RequestParam(required = false) String keyword) {
        return Result.ok(scopeService.classStudents(userContext.current(), classId, date, keyword));
    }
}
