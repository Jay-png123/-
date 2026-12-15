package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.AdminService;
import com.leave.approval.service.LeaveService;
import com.leave.approval.service.OrgAdminService;
import com.leave.approval.service.StatsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 管理端接口：申请归档、审计日志、账号与基础数据维护、统计导出。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final OrgAdminService orgAdminService;
    private final StatsService statsService;
    private final LeaveService leaveService;
    private final UserContext userContext;

    /** 自动归档保留天数：与 {@code ArchiveJob} 同源配置，页面据此说明"多少天后自动归档"。 */
    @Value("${leave.archive.auto-days:30}")
    private int autoArchiveDays;

    public AdminController(AdminService adminService, OrgAdminService orgAdminService,
                           StatsService statsService, LeaveService leaveService, UserContext userContext) {
        this.adminService = adminService;
        this.orgAdminService = orgAdminService;
        this.statsService = statsService;
        this.leaveService = leaveService;
        this.userContext = userContext;
    }

    // ---------------- 归档与审计 ----------------

    @GetMapping("/archivable")
    public Result<Map<String, Object>> archivable(@RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer pageSize) {
        Map<String, Object> data = adminService.listArchivable(userContext.current(), page, pageSize);
        // 归档以系统自动为主：页面要能说明保留期，管理员才知道"不用一条条点"
        data.put("autoArchiveDays", autoArchiveDays);
        return Result.ok(data);
    }

    /** 已归档列表：归档不等于删除，授权人员仍可只读查询。 */
    @GetMapping("/archived")
    public Result<Map<String, Object>> archived(@RequestParam(required = false) Integer page,
                                                @RequestParam(required = false) Integer pageSize) {
        return Result.ok(adminService.listArchived(userContext.current(), page, pageSize));
    }

    /**
     * 立即归档全部终态单据（管理员兜底入口）。
     *
     * <p>常规归档由 {@code ArchiveJob} 按保留期自动完成；本接口只用于"等不及定时任务"
     * 或批量补录历史数据，一次最多 500 条，返回实际归档条数。
     */
    @PostMapping("/archive-all")
    public Result<Map<String, Object>> archiveAll() {
        int archived = leaveService.archiveAllTerminal(userContext.current(), 500);
        return Result.ok(Map.of("archived", archived));
    }

    @GetMapping("/audit-logs")
    public Result<Map<String, Object>> auditLogs(@RequestParam(required = false) Integer page,
                                                 @RequestParam(required = false) Integer pageSize,
                                                 @RequestParam(required = false) String action) {
        return Result.ok(adminService.listAuditLogs(userContext.current(), page, pageSize, action));
    }

    @GetMapping("/audit-actions")
    public Result<List<String>> auditActions() {
        return Result.ok(adminService.auditActionOptions(userContext.current()));
    }

    // ---------------- 账号 ----------------

    @GetMapping("/users")
    public Result<Map<String, Object>> users(@RequestParam(required = false) Integer page,
                                             @RequestParam(required = false) Integer pageSize,
                                             @RequestParam(required = false) String keyword) {
        return Result.ok(orgAdminService.listUsers(userContext.current(), page, pageSize, keyword));
    }

    @PostMapping("/users/{id}/enabled")
    public Result<Void> setUserEnabled(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        orgAdminService.setUserEnabled(userContext.current(), id, body.get("enabled"));
        return Result.ok();
    }

    @PostMapping("/users/{id}/role")
    public Result<Void> changeRole(@PathVariable Long id, @RequestBody Map<String, String> body) {
        orgAdminService.changeUserRole(userContext.current(), id, body.get("roleCode"));
        return Result.ok();
    }

    @PostMapping("/users/{id}/scope")
    public Result<Void> changeScope(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        List<Long> classIds = toLongList(body.get("classIds"));
        List<Long> collegeIds = toLongList(body.get("collegeIds"));
        List<String> buildings = toStringList(body.get("buildings"));
        orgAdminService.changeUserScope(userContext.current(), id, classIds, collegeIds, buildings);
        return Result.ok();
    }

    private List<Long> toLongList(Object v) {
        List<Long> out = new java.util.ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    out.add(Long.valueOf(String.valueOf(o)));
                }
            }
        } else if (v != null && !String.valueOf(v).isBlank()) {
            out.add(Long.valueOf(String.valueOf(v)));
        }
        return out;
    }

    private List<String> toStringList(Object v) {
        List<String> out = new java.util.ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    out.add(String.valueOf(o).trim());
                }
            }
        } else if (v != null && !String.valueOf(v).isBlank()) {
            out.add(String.valueOf(v).trim());
        }
        return out;
    }

    // ---------------- 组织 ----------------

    @GetMapping("/org")
    public Result<Map<String, Object>> org() {
        return Result.ok(orgAdminService.listOrg(userContext.current()));
    }

    // ---------------- 假别 ----------------

    @GetMapping("/leave-types")
    public Result<List<Map<String, Object>>> leaveTypes() {
        return Result.ok(orgAdminService.listLeaveTypes(userContext.current()));
    }

    @PostMapping("/leave-types/{id}/enabled")
    public Result<Void> setLeaveTypeEnabled(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        orgAdminService.setLeaveTypeEnabled(userContext.current(), id, body.get("enabled"));
        return Result.ok();
    }

    // ---------------- 审批规则 ----------------

    @GetMapping("/approval-rules")
    public Result<List<Map<String, Object>>> rules() {
        return Result.ok(orgAdminService.listRules(userContext.current()));
    }

    @PostMapping("/approval-rules/{id}")
    public Result<Void> updateRule(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Integer minDays = intOrNull(body.get("minDays"));
        Integer minInclusive = intOrNull(body.get("minInclusive"));
        Integer maxDays = intOrNull(body.get("maxDays"));
        Integer maxInclusive = intOrNull(body.get("maxInclusive"));
        Integer visibleReason = intOrNull(body.get("visibleReason"));
        Integer enabled = intOrNull(body.get("enabled"));
        orgAdminService.updateRule(userContext.current(), id, minDays, minInclusive,
                maxDays, maxInclusive, visibleReason, enabled);
        return Result.ok();
    }

    private Integer intOrNull(Object v) {
        return v == null || "".equals(v) ? null : Integer.valueOf(String.valueOf(v));
    }

    // ---------------- 统计与导出 ----------------

    @GetMapping("/stats/org-tree")
    public Result<Map<String, Object>> statsOrgTree() {
        return Result.ok(statsService.orgTree(userContext.current()));
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) String from,
                                             @RequestParam(required = false) String to,
                                             @RequestParam(required = false) Long collegeId,
                                             @RequestParam(required = false) Long majorId,
                                             @RequestParam(required = false) Long classId,
                                             @RequestParam(required = false) String leaveType,
                                             @RequestParam(required = false) String status) {
        return Result.ok(statsService.stats(userContext.current(), from, to, collegeId, majorId,
                classId, leaveType, status));
    }

    @GetMapping("/stats/requests")
    public Result<Map<String, Object>> statsRequests(@RequestParam(required = false) Long majorId,
                                                     @RequestParam(required = false) Long classId,
                                                     @RequestParam(required = false) Long studentId,
                                                     @RequestParam(required = false) String from,
                                                     @RequestParam(required = false) String to,
                                                     @RequestParam(required = false) Integer page,
                                                     @RequestParam(required = false) Integer size) {
        return Result.ok(statsService.requests(userContext.current(), majorId, classId, studentId,
                from, to, page, size));
    }

    @GetMapping("/stats/student")
    public Result<Map<String, Object>> statsStudent(@RequestParam Long studentId,
                                                    @RequestParam(required = false) String from,
                                                    @RequestParam(required = false) String to) {
        return Result.ok(statsService.studentDetail(userContext.current(), studentId, from, to));
    }

    /**
     * 关注名单：区间内请假次数/天数异常或呈特定模式的学生。
     *
     * <p>这是教师侧的排查入口——学生自己看"比班均多几天"没有行动价值，
     * 老师需要的是"谁值得谈一次话、凭什么"。
     */
    @GetMapping("/stats/attention")
    public Result<Map<String, Object>> statsAttention(@RequestParam(required = false) String from,
                                                      @RequestParam(required = false) String to,
                                                      @RequestParam(required = false) Long collegeId,
                                                      @RequestParam(required = false) Long majorId,
                                                      @RequestParam(required = false) Long classId,
                                                      @RequestParam(required = false) Integer limit) {
        return Result.ok(statsService.attention(userContext.current(), from, to, collegeId, majorId,
                classId, limit));
    }

    @GetMapping("/export")
    public ResponseEntity<Resource> export(@RequestParam(required = false) String from,
                                           @RequestParam(required = false) String to,
                                           @RequestParam(required = false) Long collegeId,
                                           @RequestParam(required = false) Long majorId,
                                           @RequestParam(required = false) Long classId,
                                           @RequestParam(required = false) String leaveType,
                                           @RequestParam(required = false) String status) {
        String csv = statsService.exportCsv(userContext.current(), from, to, collegeId, majorId, classId, leaveType, status);
        String name = URLEncoder.encode(statsService.exportFileName(from, to), StandardCharsets.UTF_8)
                .replace("+", "%20");
        // exportCsv 已带 UTF-8 BOM，这里不再重复拼接，避免 Excel 首格出现乱码字符
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(new ByteArrayResource(body));
    }
}
