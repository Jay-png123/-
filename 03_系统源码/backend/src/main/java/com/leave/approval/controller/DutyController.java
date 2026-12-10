package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.AttendanceService;
import com.leave.approval.service.DormService;
import com.leave.approval.service.TeacherService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 任课教师与查寝人员的只读视图：按课程、按宿舍查看请假情况。 */
@RestController
@RequestMapping("/api/duty")
public class DutyController {

    private final TeacherService teacherService;
    private final DormService dormService;
    private final AttendanceService attendanceService;
    private final UserContext userContext;

    public DutyController(TeacherService teacherService, DormService dormService,
                          AttendanceService attendanceService, UserContext userContext) {
        this.teacherService = teacherService;
        this.dormService = dormService;
        this.attendanceService = attendanceService;
        this.userContext = userContext;
    }

    /** 任课教师：我的课程 + 当天请假学生。 */
    @GetMapping("/teacher/schedule")
    public Result<Map<String, Object>> schedule(@RequestParam(required = false) String date) {
        return Result.ok(teacherService.schedule(userContext.current(), date));
    }

    /** 查寝人员：我的楼栋房间 + 当天不在寝室的学生。 */
    @GetMapping("/dorm/rooms")
    public Result<Map<String, Object>> dormRooms(@RequestParam(required = false) String date) {
        return Result.ok(dormService.rooms(userContext.current(), date));
    }

    /** 查寝人员：随机抽查指定人数的住宿学生及请假状态。 */
    @GetMapping("/dorm/spot-check")
    public Result<Map<String, Object>> dormSpotCheck(@RequestParam(required = false) String date,
                                                      @RequestParam(required = false) Integer size) {
        return Result.ok(dormService.spotCheck(userContext.current(), date, size));
    }

    /** 考勤人员：职责班级内的批准状态与有效时间（不返回原因/附件）。 */
    @GetMapping("/attendance/leaves")
    public Result<Map<String, Object>> attendanceLeaves(@RequestParam(required = false) String date) {
        return Result.ok(attendanceService.leaves(userContext.current(), date));
    }
}
