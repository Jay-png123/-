package com.leave.approval.controller;

import com.leave.approval.common.BusinessException;
import com.leave.approval.common.Result;
import com.leave.approval.dto.ApprovalDto;
import com.leave.approval.dto.CheckInDto;
import com.leave.approval.dto.LeaveRequestDto;
import com.leave.approval.dto.VerifyReturnDto;
import com.leave.approval.entity.ApprovalStep;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.LeaveService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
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

    /** 审批链预览：按假别与天数返回将经过的审批层级（只读，不生成节点）。 */
    @GetMapping("/route-preview")
    public Result<Map<String, Object>> routePreview(@RequestParam(required = false) Long leaveTypeId,
                                                   @RequestParam(required = false) Double days,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        if (startTime != null || endTime != null) {
            return Result.ok(leaveService.previewRoute(startTime, endTime, leaveTypeId));
        }
        return Result.ok(leaveService.previewRoute(days == null ? 0 : days, leaveTypeId));
    }

    /** 我的申请状态汇总（服务端全量统计，不受分页影响）。 */
    @GetMapping("/mine/summary")
    public Result<Map<String, Object>> mySummary() {
        return Result.ok(leaveService.mySummary(userContext.current()));
    }

    /**
     * 个人 vs 同班（本学期）：需求 §1.5(2) 的学生自查入口。
     *
     * <p>只返回本人三项、同班均值与相对位置；同班有效样本不足 5 人时不出均值。
     * 曾经这里直接 403 说"仅供教职工履职查看"，但需求从未撤销这条，
     * 接口不能只靠注释停用——要么按需求实现，要么正式改需求。
     */
    @GetMapping("/mine/comparison")
    public Result<Map<String, Object>> comparison() {
        return Result.ok(leaveService.myComparison(userContext.current()));
    }

    /** 我的申请（有界分页，支持按状态、假别服务端筛选）。 */
    @GetMapping("/mine")
    public Result<Map<String, Object>> mine(@RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer pageSize,
                                            @RequestParam(required = false) String status,
                                            @RequestParam(required = false) String typeName) {
        return Result.ok(leaveService.myRequests(userContext.current(), page, pageSize, status, typeName));
    }

    /** 教师待办（有界分页）。 */
    @GetMapping("/pending")
    public Result<Map<String, Object>> pending(@RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer pageSize) {
        return Result.ok(leaveService.pendingForTeacher(userContext.current(), page, pageSize));
    }

    /** 审批人已办列表。 */
    @GetMapping("/handled")
    public Result<Map<String, Object>> handled(@RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer pageSize,
                                               @RequestParam(required = false) String typeName,
                                               @RequestParam(required = false) String className,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return Result.ok(leaveService.handled(userContext.current(), page, pageSize, typeName, className, from, to));
    }

    /** 逾期待销假（仍按辅导员所带班级授权）。 */
    @GetMapping("/check-in/overdue")
    public Result<Map<String, Object>> checkInOverdue(@RequestParam(required = false) Integer page,
                                                      @RequestParam(required = false) Integer pageSize,
                                                      @RequestParam(required = false) String typeName,
                                                      @RequestParam(required = false) String className,
                                                      @RequestParam(required = false) Long requestId) {
        return Result.ok(leaveService.checkInOverdue(userContext.current(), page, pageSize, typeName, className, requestId));
    }
    /** 辅导员销假待核验。 */
    @GetMapping("/check-in/pending")
    public Result<Map<String, Object>> checkInPending(@RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer pageSize,
                                                       @RequestParam(required = false) String typeName,
                                                       @RequestParam(required = false) String className,
                                                       @RequestParam(required = false) Long requestId) {
        return Result.ok(leaveService.checkInPending(userContext.current(), page, pageSize, typeName, className, requestId));
    }

    /** 申请详情（服务端对象级鉴权，无权不返回敏感字段）。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(leaveService.detail(userContext.current(), id));
    }

    /** 审批步骤记录（服务端对象级鉴权）。 */
    @GetMapping("/{id}/steps")
    public Result<List<ApprovalStep>> steps(@PathVariable Long id) {
        return Result.ok(leaveService.steps(userContext.current(), id));
    }

    /**
     * 相似申请提示（请假原因查重）：仅当前节点审批人可用。
     * 返回相似度分值与脱敏元信息，不含原因明文与同学姓名；高分仅提示，不自动拒批。
     */
    @GetMapping("/{id}/similar")
    public Result<Map<String, Object>> similar(@PathVariable Long id) {
        return Result.ok(leaveService.similarRequests(userContext.current(), id));
    }

    /** 审批。 */
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @Valid @RequestBody ApprovalDto dto) {
        leaveService.approve(userContext.current(), id, dto);
        return Result.ok();
    }

    /** 退回补充后重新提交：生成新版本与新审批轮次，从第 1 级重审。 */
    @PostMapping("/{id}/resubmit")
    public Result<Void> resubmit(@PathVariable Long id, @Valid @RequestBody LeaveRequestDto dto) {
        leaveService.resubmit(userContext.current(), id, dto);
        return Result.ok();
    }

    /** 撤销。 */
    @PostMapping("/{id}/revoke")
    public Result<Void> revoke(@PathVariable Long id) {
        leaveService.revoke(userContext.current(), id);
        return Result.ok();
    }

    /** 阶段一：学生本人确认返校。 */
    @PostMapping("/{id}/check-in")
    public Result<Map<String, Object>> checkIn(@PathVariable Long id, @Valid @RequestBody CheckInDto dto) {
        return Result.ok(leaveService.confirmReturn(userContext.current(), id, dto));
    }

    /** 教师代登记返校：本班辅导员或管理员为授权范围内申请登记并直接完成销假。 */
    @PostMapping("/{id}/check-in/on-behalf")
    public Result<Map<String, Object>> checkInOnBehalf(@PathVariable Long id,
                                                       @Valid @RequestBody CheckInDto dto) {
        return Result.ok(leaveService.checkInOnBehalf(userContext.current(), id, dto));
    }

    /** 阶段二：所属班级辅导员核验。 */
    @PostMapping("/{id}/check-in/verify")
    public Result<Map<String, Object>> verifyCheckIn(@PathVariable Long id, @Valid @RequestBody VerifyReturnDto dto) {
        return Result.ok(leaveService.verifyReturn(userContext.current(), id, dto));
    }

    /** 销假进度查询。 */
    @GetMapping("/{id}/check-in")
    public Result<Map<String, Object>> checkInProgress(@PathVariable Long id) {
        return Result.ok(leaveService.checkInProgress(userContext.current(), id));
    }

    /** 逾期人工核实：返校三日未完成销假时，辅导员登记核实结果。 */
    @PostMapping("/{id}/check-in/overdue-review")
    public Result<Map<String, Object>> overdueReview(@PathVariable Long id,
                                                      @Valid @RequestBody VerifyReturnDto dto) {
        return Result.ok(leaveService.overdueReview(userContext.current(), id, dto));
    }

    /** 归档。 */
    @PostMapping("/{id}/archive")
    public Result<Void> archive(@PathVariable Long id) {
        leaveService.archive(userContext.current(), id);
        return Result.ok();
    }
}
