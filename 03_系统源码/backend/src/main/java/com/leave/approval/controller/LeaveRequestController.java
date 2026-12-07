package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.dto.ApprovalDto;
import com.leave.approval.dto.LeaveRequestDto;
import com.leave.approval.entity.ApprovalStep;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.LeaveService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/requests")
public class LeaveRequestController {

    private final LeaveService leaveService;
    private final UserContext userContext;

    public LeaveRequestController(LeaveService leaveService, UserContext userContext) {
        this.leaveService = leaveService;
        this.userContext = userContext;
    }

    /** 学生提交申请/续假。 */
    @PostMapping
    public Result<Long> submit(@Valid @RequestBody LeaveRequestDto dto) {
        LoginUser user = userContext.current();
        return Result.ok(leaveService.submit(user, dto));
    }

    /** 我的申请。 */
    @GetMapping("/mine")
    public Result<List<Map<String, Object>>> mine() {
        return Result.ok(leaveService.myRequests(userContext.current()));
    }

    /** 教师待办。 */
    @GetMapping("/pending")
    public Result<List<Map<String, Object>>> pending() {
        return Result.ok(leaveService.pendingForTeacher(userContext.current()));
    }

    /** 申请详情。 */
    @GetMapping("/{id}")
    public Result<LeaveRequest> detail(@PathVariable Long id) {
        return Result.ok(leaveService.detail(id));
    }

    /** 审批步骤记录。 */
    @GetMapping("/{id}/steps")
    public Result<List<ApprovalStep>> steps(@PathVariable Long id) {
        return Result.ok(leaveService.steps(id));
    }

    /** 审批。 */
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody ApprovalDto dto) {
        leaveService.approve(userContext.current(), id, dto);
        return Result.ok();
    }

    /** 撤销。 */
    @PostMapping("/{id}/revoke")
    public Result<Void> revoke(@PathVariable Long id) {
        leaveService.revoke(userContext.current(), id);
        return Result.ok();
    }

    /** 销假/返校登记。 */
    @PostMapping("/{id}/check-in")
    public Result<Void> checkIn(@PathVariable Long id) {
        leaveService.checkIn(userContext.current(), id);
        return Result.ok();
    }

    /** 归档。 */
    @PostMapping("/{id}/archive")
    public Result<Void> archive(@PathVariable Long id) {
        leaveService.archive(userContext.current(), id);
        return Result.ok();
    }
}
