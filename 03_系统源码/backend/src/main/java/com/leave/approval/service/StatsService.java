package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.mapper.AuditLogMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.Map;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 管理端统计与导出：按状态/假别/班级汇总，并导出 CSV（带 BOM，Excel 可直接打开）。 */
@Service
public class StatsService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String OFF_CAMPUS_YES = "YES";

    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final SysUserMapper userMapper;
    private final DataScopeService scopeService;
    private final com.leave.approval.mapper.StatsMapper statsMapper;
    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public StatsService(LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                        SysUserMapper userMapper, DataScopeService scopeService,
                        com.leave.approval.mapper.StatsMapper statsMapper,
                        AuditLogMapper auditLogMapper, ObjectMapper objectMapper, Clock clock) {
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.userMapper = userMapper;
        this.scopeService = scopeService;
        this.statsMapper = statsMapper;
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    private List<Long> statsScope(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        if (scopeService.hasRole(me.getId(), "ADMIN")) {
            return null;
        }
        if (!scopeService.hasRole(me.getId(), "MANAGER")) {
            throw new BusinessException(403, "仅管理员或学院管理人员可访问统计");
        }
        List<Long> colleges = new ArrayList<>(scopeService.collegeIds(me.getId()));
        if (colleges.isEmpty()) {
            throw new BusinessException(403, "学院管理账号未配置学院范围");
        }
        return colleges;
    }

    private LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            throw new BusinessException(400, "日期格式应为 yyyy-MM-dd");
        }
    }

    private List<LeaveRequest> load(String from, String to, List<Long> collegeIds) {
        LambdaQueryWrapper<LeaveRequest> w = new LambdaQueryWrapper<>();
        if (from != null && !from.isBlank()) {
            w.ge(LeaveRequest::getCreatedAt, parseDate(from).atStartOfDay());
        }
        if (to != null && !to.isBlank()) {
            w.lt(LeaveRequest::getCreatedAt, parseDate(to).plusDays(1).atStartOfDay());
        }
        List<LeaveRequest> all = requestMapper.selectList(w.orderByDesc(LeaveRequest::getCreatedAt));
        if (collegeIds == null) {
            return all;
        }
        Map<Long, LeaveRequestRevision> revs = revisionsOf(all);
        return all.stream().filter(r -> {
            LeaveRequestRevision rev = revs.get(r.getId());
            return rev != null && collegeIds.contains(rev.getCollegeIdSnapshot());
        }).toList();
    }

    private Map<Long, LeaveRequestRevision> revisionsOf(List<LeaveRequest> requests) {
        Map<Long, LeaveRequestRevision> map = new LinkedHashMap<>();
        if (requests.isEmpty()) {
            return map;
        }
        List<Long> ids = requests.stream().map(LeaveRequest::getId).toList();
        List<LeaveRequestRevision> revs = revisionMapper.selectList(
                new LambdaQueryWrapper<LeaveRequestRevision>().in(LeaveRequestRevision::getRequestId, ids));
        Map<Long, Integer> current = new LinkedHashMap<>();
        for (LeaveRequest r : requests) {
            current.put(r.getId(), r.getCurrentRevisionNo());
        }
        for (LeaveRequestRevision rev : revs) {
            Integer want = current.get(rev.getRequestId());
            if (want != null && want.equals(rev.getRevisionNo())) {
                map.put(rev.getRequestId(), rev);
            }
        }
        return map;
    }

    /** 汇总：状态分布、假别分布、班级分布、总条数与总天数（数据库内聚合）。 */
    public Map<String, Object> stats(LoginUser login, String from, String to) {
        List<Long> collegeIds = statsScope(login);
        java.time.LocalDateTime start = (from == null || from.isBlank())
                ? java.time.LocalDateTime.of(2000, 1, 1, 0, 0) : parseDate(from).atStartOfDay();
        java.time.LocalDateTime end = (to == null || to.isBlank())
                ? java.time.LocalDateTime.of(2100, 1, 1, 0, 0)
                : parseDate(to).plusDays(1).atStartOfDay();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from);
        data.put("to", to);
        data.put("collegeIds", collegeIds == null ? List.of() : collegeIds);
        Map<String, Object> summary = statsMapper.summary(start, end, collegeIds);
        int total = summary == null ? 0 : ((Number) summary.getOrDefault("total", 0)).intValue();
        double totalDays = summary == null ? 0 : ((Number) summary.getOrDefault("totalDays", 0)).doubleValue();
        data.put("total", total);
        data.put("totalDays", totalDays);
        data.put("byStatus", statsMapper.countByStatus(start, end, collegeIds));
        data.put("byType", statsMapper.countByType(start, end, collegeIds));
        data.put("byClass", buildByClass(statsMapper.countByClass(start, end, collegeIds)));
        data.put("trend", statsMapper.countByDay(start, end, collegeIds));
        data.put("kpi", buildKpi(collegeIds, start, end, total));
        return data;
    }

    /**
     * 管理口径 KPI：在册学生数、在假人数、请假率、审批时效、销假及时率。
     *
     * <p>口径约定（{@link com.leave.approval.common.LeaveTimeScope}）：
     * <ul>
     *   <li>请假率 = 区间内申请人次 ÷ 在册学生数（分母为当前生效班级归属的 STUDENT 去重数）</li>
     *   <li>在假人数 = 当前时刻处于请假区间内的学生数，不受 from/to 影响</li>
     *   <li>审批时效 = 提交时间 → 末级通过时间的平均小时数，只统计已走完审批链的申请</li>
     *   <li>销假及时率 = 实际返校不晚于计划返校的条数 ÷ 已完成销假条数（累计，不受区间影响）</li>
     * </ul>
     */
    private Map<String, Object> buildKpi(List<Long> collegeIds, java.time.LocalDateTime start,
                                         java.time.LocalDateTime end, int total) {
        Map<String, Object> kpi = new LinkedHashMap<>();
        Map<String, Object> studentRow = statsMapper.countStudents(collegeIds);
        int students = studentRow == null ? 0 : ((Number) studentRow.getOrDefault("studentCount", 0)).intValue();
        Map<String, Object> onLeaveRow = statsMapper.countOnLeaveNow(collegeIds);
        int onLeave = onLeaveRow == null ? 0 : ((Number) onLeaveRow.getOrDefault("onLeave", 0)).intValue();
        Map<String, Object> avgRow = statsMapper.avgApproveHours(start, end, collegeIds);
        Double avgHours = avgRow == null || avgRow.get("avgHours") == null
                ? null : Math.round(((Number) avgRow.get("avgHours")).doubleValue() * 10) / 10.0;
        Map<String, Object> onTimeRow = statsMapper.onTimeSummary(collegeIds);
        int due = onTimeRow == null ? 0 : ((Number) onTimeRow.getOrDefault("dueCount", 0)).intValue();
        int onTime = onTimeRow == null ? 0 : ((Number) onTimeRow.getOrDefault("onTimeCount", 0)).intValue();

        kpi.put("studentCount", students);
        kpi.put("onLeave", onLeave);
        // 人次 ÷ 在册人数，保留三位小数（页面按百分比展示）
        kpi.put("leaveRate", students > 0 ? Math.round(total * 1000.0 / students) / 1000.0 : null);
        kpi.put("avgApproveHours", avgHours);
        kpi.put("dueCount", due);
        kpi.put("onTimeCount", onTime);
        kpi.put("onTimeRate", due > 0 ? Math.round(onTime * 1000.0 / due) / 1000.0 : null);
        return kpi;
    }

    /** 班级分布取前 5，其余汇总为“其他 N 个班”（不暴露尾部班级身份）。 */
    private List<Map<String, Object>> buildByClass(List<Map<String, Object>> rows) {
        int top = 5;
        List<Map<String, Object>> out = new ArrayList<>();
        long other = 0;
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            if (i < top) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("classId", row.get("classId"));
                item.put("name", row.get("className"));
                item.put("count", row.get("count"));
                out.add(item);
            } else {
                other += ((Number) row.getOrDefault("count", 0)).longValue();
            }
        }
        if (other > 0) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("classId", null);
            item.put("name", "其他 " + (rows.size() - top) + " 个班");
            item.put("count", other);
            out.add(item);
        }
        return out;
    }

    /**
     * 统计明细：按班级/学生下钻的申请记录，只给履职字段，不含原因/去向/附件。
     * 范围仍按 statsScope 校验；分页返回。
     */
    public Map<String, Object> requests(LoginUser login, Long classId, Long studentId,
                                        String from, String to, Integer page, Integer size) {
        List<Long> collegeIds = statsScope(login);
        java.time.LocalDateTime start = (from == null || from.isBlank())
                ? java.time.LocalDateTime.of(2000, 1, 1, 0, 0) : parseDate(from).atStartOfDay();
        java.time.LocalDateTime end = (to == null || to.isBlank())
                ? java.time.LocalDateTime.of(2100, 1, 1, 0, 0)
                : parseDate(to).plusDays(1).atStartOfDay();
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, 100);
        int offset = (pageNo - 1) * pageSize;

        List<Map<String, Object>> items = statsMapper.statsRequests(start, end, collegeIds,
                classId, studentId, pageSize, offset);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", pageNo);
        data.put("size", pageSize);
        return data;
    }

    /**
     * 个人受限视图：只给次数、总天数、假别构成、最近一次时间；不含原因/去向/附件。
     * 每次访问写审计 STATS_STUDENT_VIEW。
     */
    public Map<String, Object> studentDetail(LoginUser login, Long studentId, String from, String to) {
        List<Long> collegeIds = statsScope(login);
        if (studentId == null) {
            throw new BusinessException(400, "缺少学生标识");
        }
        java.time.LocalDateTime start = (from == null || from.isBlank())
                ? java.time.LocalDateTime.of(2000, 1, 1, 0, 0) : parseDate(from).atStartOfDay();
        java.time.LocalDateTime end = (to == null || to.isBlank())
                ? java.time.LocalDateTime.of(2100, 1, 1, 0, 0)
                : parseDate(to).plusDays(1).atStartOfDay();

        Map<String, Object> summary = statsMapper.studentSummary(start, end, collegeIds, studentId);
        List<Map<String, Object>> breakdown = statsMapper.studentTypeBreakdown(start, end, collegeIds, studentId);
        auditStudentView(login, studentId, collegeIds);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("studentId", studentId);
        data.put("times", summary == null ? 0 : ((Number) summary.getOrDefault("times", 0)).intValue());
        data.put("totalDays", summary == null ? 0 : ((Number) summary.getOrDefault("totalDays", 0)).doubleValue());
        data.put("lastTime", summary == null ? null : summary.get("lastTime"));
        data.put("byType", breakdown);
        return data;
    }

    /** 个人维度查看留痕：仅记录谁在何时查看了哪个学生的聚合视图。 */
    private void auditStudentView(LoginUser login, Long studentId, List<Long> collegeIds) {
        AuditLog log = new AuditLog();
        log.setOperatorId(login.getUserId());
        SysUser operator = userMapper.selectById(login.getUserId());
        log.setOperatorRoleCode(operator == null ? null : operator.getRoleCode());
        log.setActionCode("STATS_STUDENT_VIEW");
        log.setTargetType("STUDENT");
        log.setTargetId(studentId);
        log.setResult("SUCCESS");
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("note", "统计下钻查看学生聚合");
            detail.put("colleges", collegeIds == null ? "ALL" : collegeIds);
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(java.time.LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }

    private List<Map<String, Object>> toPairs(Map<String, Integer> m) {
        List<Map<String, Object>> out = new ArrayList<>();
        m.forEach((k, v) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", k);
            item.put("count", v);
            out.add(item);
        });
        return out;
    }

    /** 导出明细 CSV。用 tab 分隔，避免学生姓名中的逗号破坏列。 */
    public String exportCsv(LoginUser login, String from, String to) {
        List<Long> collegeIds = statsScope(login);
        List<LeaveRequest> requests = load(from, to, collegeIds);
        Map<Long, LeaveRequestRevision> revs = revisionsOf(requests);
        auditExport(login, from, to, requests.size(), collegeIds);
        StringBuilder sb = new StringBuilder();
        sb.append("单号\t学生\t班级\t假别\t开始时间\t结束时间\t时长\t离校/不离校\t离校时间\t计划返校时间\t外出地点\t状态\n");
        for (LeaveRequest r : requests) {
            LeaveRequestRevision rev = revs.get(r.getId());
            sb.append(csvSafe(r.getRequestNo())).append('\t');
            sb.append(rev == null ? "" : csvSafe(rev.getStudentNameSnapshot())).append('\t');
            sb.append(rev == null ? "" : csvSafe(rev.getClassNameSnapshot())).append('\t');
            sb.append(rev == null ? "" : csvSafe(rev.getLeaveTypeNameSnapshot())).append('\t');
            sb.append(rev == null || rev.getStartTime() == null ? "" : rev.getStartTime().format(TIME)).append('\t');
            sb.append(rev == null || rev.getEndTime() == null ? "" : rev.getEndTime().format(TIME)).append('\t');
            Object days = (rev == null || rev.getDurationDays() == null) ? "" : rev.getDurationDays();
            sb.append(days).append('\t');
            sb.append(rev == null ? "" : (OFF_CAMPUS_YES.equals(rev.getOffCampus()) ? "离校" : "不离校")).append('\t');
            sb.append(rev == null || rev.getDepartureTime() == null ? "" : rev.getDepartureTime().format(TIME)).append('\t');
            sb.append(rev == null || rev.getPlannedReturnTime() == null ? "" : rev.getPlannedReturnTime().format(TIME)).append('\t');
            sb.append(rev == null ? "" : csvSafe(rev.getDestination())).append('\t');
            sb.append(csvSafe(r.getStatus())).append('\n');
        }
        return sb.toString();
    }

    /** 导出属于“查询/下载/导出留痕”要求的一部分，必须写审计。 */
    private void auditExport(LoginUser login, String from, String to, int rows, List<Long> collegeIds) {
        AuditLog log = new AuditLog();
        log.setOperatorId(login.getUserId());
        SysUser operator = userMapper.selectById(login.getUserId());
        log.setOperatorRoleCode(operator == null ? null : operator.getRoleCode());
        log.setActionCode("LEAVE_EXPORT");
        log.setTargetType("STATS");
        log.setTargetId(null);
        log.setResult("SUCCESS");
        try {
            Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("note", "导出请假统计");
            detail.put("from", from == null ? "" : from);
            detail.put("to", to == null ? "" : to);
            detail.put("rows", rows);
            detail.put("colleges", collegeIds == null ? "ALL" : collegeIds);
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(java.time.LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }

    private String nvl(String s) {
        return s == null ? "" : s.replace("\t", " ").replace("\n", " ").replace("\r", " ");
    }

    /** 防止 Excel 把导出字段当公式执行。 */
    private String csvSafe(String s) {
        String v = nvl(s);
        return !v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    }

    /** 文件名：请假统计_from_to.csv */
    public String exportFileName(String from, String to) {
        String f = (from == null || from.isBlank()) ? "全部" : from.trim();
        String t = (to == null || to.isBlank()) ? "全部" : to.trim();
        return "请假统计_" + f + "_" + t + ".csv";
    }
}
