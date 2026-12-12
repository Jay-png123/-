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

    /** 查寝人员：全校房间与住宿学生，可按区/栋/层/房号定位并按姓名/学号检索。 */
    @GetMapping("/dorm/rooms")
    public Result<Map<String, Object>> dormRooms(@RequestParam(required = false) String date,
                                                  @RequestParam(required = false) String area,
                                                  @RequestParam(required = false) String building,
                                                  @RequestParam(required = false) Integer floorNo,
                                                  @RequestParam(required = false) String roomNo,
                                                  @RequestParam(required = false) String keyword) {
        return Result.ok(dormService.rooms(userContext.current(), date, area, building, floorNo, roomNo, keyword));
    }

    /** 查寝人员：四级定位筛选项（区/栋/层）。 */
    @GetMapping("/dorm/filters")
    public Result<Map<String, Object>> dormFilters() {
        return Result.ok(dormService.filters(userContext.current()));
    }

    /** 考勤人员：职责班级内的批准状态与有效时间（不返回原因/附件）。 */
    @GetMapping("/attendance/leaves")
    public Result<Map<String, Object>> attendanceLeaves(@RequestParam(required = false) String date) {
        return Result.ok(attendanceService.leaves(userContext.current(), date));
    }

    /** 考勤人员：可见范围内的学院、专业、年级筛选项。 */
    @GetMapping("/attendance/filters")
    public Result<Map<String, Object>> attendanceFilters() {
        return Result.ok(attendanceService.filters(userContext.current()));
    }

    /** 考勤人员：班级总览（在册/在假/待审），可按学院、专业、年级、关键字过滤。 */
    @GetMapping("/attendance/classes")
    public Result<Map<String, Object>> attendanceClasses(@RequestParam(required = false) Long collegeId,
                                                         @RequestParam(required = false) Long majorId,
                                                         @RequestParam(required = false) String grade,
                                                         @RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String date) {
        return Result.ok(attendanceService.classes(userContext.current(), collegeId, majorId, grade, keyword, date));
    }
}
