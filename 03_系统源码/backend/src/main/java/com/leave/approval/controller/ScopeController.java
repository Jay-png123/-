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

    /**
     * 组织层级树：学院 → 专业 → 班级，每级带在册 / 在假 / 待审计数。
     *
     * <p>只返回授权范围内的节点，供班级名册与考勤查询共用同一套下钻结构。
     */
    @GetMapping("/tree")
    public Result<Map<String, Object>> tree(@RequestParam(required = false) String date) {
        return Result.ok(scopeService.tree(userContext.current(), date));
    }

    /**
     * 个人视角：某个学生本人的请假记录（单号、状态、假别、起止、时长）。
     *
     * <p>不含请假原因、去向与附件；学生超出授权范围时按越权拒绝。
     */
    @GetMapping("/students/{studentId}/leaves")
    public Result<Map<String, Object>> studentLeaves(@PathVariable Long studentId,
                                                      @RequestParam(required = false) Integer limit) {
        return Result.ok(scopeService.studentLeaves(userContext.current(), studentId, limit));
    }

    /**
     * 四级视角学生明细：学院 / 专业 / 班级 / 学生个人任选一级，
     * 返回该范围内的学生当日履职状态。
     */
    @GetMapping("/students")
    public Result<Map<String, Object>> students(@RequestParam(required = false) Long collegeId,
                                                @RequestParam(required = false) Long majorId,
                                                @RequestParam(required = false) Long classId,
                                                @RequestParam(required = false) Long studentId,
                                                @RequestParam(required = false) String date,
                                                @RequestParam(required = false) String keyword) {
        return Result.ok(scopeService.scopeStudents(userContext.current(), collegeId, majorId,
                classId, studentId, date, keyword));
    }

    /** 班级名册：学生状态与履职字段，不含原因/去向/附件。 */
    @GetMapping("/classes/{classId}/students")
    public Result<Map<String, Object>> classStudents(@PathVariable Long classId,
                                                     @RequestParam(required = false) String date,
                                                     @RequestParam(required = false) String keyword) {
        return Result.ok(scopeService.classStudents(userContext.current(), classId, date, keyword));
    }
}
