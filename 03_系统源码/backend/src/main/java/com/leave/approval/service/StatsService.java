package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.SysUser;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.OrgMajorMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.ScopeMapper;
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
    private final OrgCollegeMapper collegeMapper;
    private final OrgMajorMapper majorMapper;
    private final OrgClassMapper classMapper;
    private final ScopeMapper scopeMapper;
    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final AuditService auditService;

    public StatsService(LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                        SysUserMapper userMapper, DataScopeService scopeService,
                        com.leave.approval.mapper.StatsMapper statsMapper,
                        OrgCollegeMapper collegeMapper, OrgMajorMapper majorMapper,
                        OrgClassMapper classMapper, ScopeMapper scopeMapper,
                        AuditLogMapper auditLogMapper, ObjectMapper objectMapper, Clock clock,
                        AuditService auditService) {
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.userMapper = userMapper;
        this.scopeService = scopeService;
        this.statsMapper = statsMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.classMapper = classMapper;
        this.scopeMapper = scopeMapper;
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.auditService = auditService;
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
            auditService.denied(me, "STATS_ACCESS", "STATS", null,
                    "非管理员/学院管理账号访问统计被拒绝", null);
            throw new BusinessException(403, "仅管理员或学院管理人员可访问统计");
        }
        List<Long> colleges = new ArrayList<>(scopeService.collegeIds(me.getId()));
        if (colleges.isEmpty()) {
            auditService.denied(me, "STATS_ACCESS", "STATS", null,
                    "学院管理账号未配置学院范围", null);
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

    /** 汇总：状态/假别/专业/班级分布、按日趋势（人次+天数）、总条数与总天数（数据库内聚合）。 */
    public Map<String, Object> stats(LoginUser login, String from, String to,
                                     Long collegeId, Long majorId, Long classId,
                                     String leaveType, String status) {
        List<Long> collegeIds = statsScope(login);
        if (collegeId != null) {
            // 单选学院收窄：仍须落在授权范围内，越权学院自动回退为空集合（前端不可选，防御性校验）。
            if (collegeIds == null || collegeIds.contains(collegeId)) {
                collegeIds = List.of(collegeId);
            } else {
                collegeIds = List.of();
            }
        }
        java.time.LocalDateTime start = (from == null || from.isBlank())
                ? java.time.LocalDateTime.of(2000, 1, 1, 0, 0) : parseDate(from).atStartOfDay();
        java.time.LocalDateTime end = (to == null || to.isBlank())
                ? java.time.LocalDateTime.of(2100, 1, 1, 0, 0)
                : parseDate(to).plusDays(1).atStartOfDay();

        String leaveTypeName = leaveType == null || leaveType.isBlank() ? null : leaveType.trim();
        String statusCode = status == null || status.isBlank() ? null : status.trim();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from);
        data.put("to", to);
        data.put("collegeIds", collegeIds == null ? List.of() : collegeIds);
        Map<String, Object> summary = statsMapper.summary(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode);
        int total = summary == null ? 0 : ((Number) summary.getOrDefault("total", 0)).intValue();
        double totalDays = summary == null ? 0 : ((Number) summary.getOrDefault("totalDays", 0)).doubleValue();
        data.put("total", total);
        data.put("totalDays", totalDays);
        data.put("byStatus", statsMapper.countByStatus(start, end, collegeIds, classId, majorId, statusCode));
        data.put("byType", statsMapper.countByType(start, end, collegeIds, classId, majorId, statusCode));
        data.put("byMajor", statsMapper.countByMajor(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("byClass", statsMapper.countByClass(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        // 班级 × 假别交叉分布（热力图数据源）：假别是热力图自身的列维度，
        // 按假别筛选时该维度被压平为单列，热力图失去意义，直接返回空由前端隐藏。
        data.put("heatmap", leaveTypeName == null
                ? statsMapper.countByClassAndType(start, end, collegeIds, classId, majorId, statusCode)
                : List.of());
        data.put("trend", statsMapper.countByDay(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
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

    /**
     * 组织树：可见范围内 学院 → 专业 → 班级，班级节点附在册学生数，供看板层级下钻与筛选联动。
     * 学院范围仍按 statsScope 校验；ADMIN 可见全部学院。
     */
    public Map<String, Object> orgTree(LoginUser login) {
        List<Long> collegeIds = statsScope(login);
        List<OrgCollege> colleges = collegeMapper.selectList(
                new LambdaQueryWrapper<OrgCollege>().eq(OrgCollege::getEnabled, 1)
                        .in(collegeIds != null && !collegeIds.isEmpty(), OrgCollege::getId, collegeIds)
                        .orderByAsc(OrgCollege::getId));

        List<Map<String, Object>> collegeNodes = new ArrayList<>();
        for (OrgCollege college : colleges) {
            List<OrgMajor> majors = majorMapper.selectList(
                    new LambdaQueryWrapper<OrgMajor>().eq(OrgMajor::getEnabled, 1)
                            .eq(OrgMajor::getCollegeId, college.getId())
                            .orderByAsc(OrgMajor::getId));
            List<Map<String, Object>> majorNodes = new ArrayList<>();
            for (OrgMajor major : majors) {
                List<OrgClass> classes = classMapper.selectList(
                        new LambdaQueryWrapper<OrgClass>().eq(OrgClass::getEnabled, 1)
                                .eq(OrgClass::getMajorId, major.getId())
                                .orderByAsc(OrgClass::getId));
                List<Map<String, Object>> classNodes = new ArrayList<>();
                for (OrgClass cls : classes) {
                    Map<String, Object> node = new LinkedHashMap<>();
                    node.put("classId", cls.getId());
                    node.put("name", cls.getName());
                    node.put("grade", cls.getGrade());
                    node.put("studentCount", scopeMapper.selectStudentUserIdsByClass(cls.getId()).size());
                    classNodes.add(node);
                }
                Map<String, Object> majorNode = new LinkedHashMap<>();
                majorNode.put("majorId", major.getId());
                majorNode.put("name", major.getName());
                majorNode.put("children", classNodes);
                majorNodes.add(majorNode);
            }
            Map<String, Object> collegeNode = new LinkedHashMap<>();
            collegeNode.put("collegeId", college.getId());
            collegeNode.put("name", college.getName());
            collegeNode.put("children", majorNodes);
            collegeNodes.add(collegeNode);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tree", collegeNodes);
        return data;
    }

    /**
     * 统计明细：按专业/班级/学生下钻的申请记录，只给履职字段，不含原因/去向/附件。
     * 范围仍按 statsScope 校验；分页返回。
     */
    public Map<String, Object> requests(LoginUser login, Long majorId, Long classId, Long studentId,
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
                classId, majorId, studentId, pageSize, offset);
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

    /** 导出明细 CSV（逗号分隔、RFC 4180 转义、中文状态）。 */
    public String exportCsv(LoginUser login, String from, String to) {
        List<Long> collegeIds = statsScope(login);
        List<LeaveRequest> requests = load(from, to, collegeIds);
        Map<Long, LeaveRequestRevision> revs = revisionsOf(requests);
        StringBuilder sb = new StringBuilder();
        // BOM 让 Excel 直接按 UTF-8 打开，避免中文乱码
        sb.append('\uFEFF');
        sb.append(csvRow("单号", "学生", "班级", "假别", "开始时间", "结束时间", "时长（天）",
                "离校/不离校", "离校时间", "计划返校时间", "外出地点", "状态"));
        for (LeaveRequest r : requests) {
            LeaveRequestRevision rev = revs.get(r.getId());
            sb.append(csvRow(
                    r.getRequestNo(),
                    rev == null ? "" : rev.getStudentNameSnapshot(),
                    rev == null ? "" : rev.getClassNameSnapshot(),
                    rev == null ? "" : rev.getLeaveTypeNameSnapshot(),
                    rev == null || rev.getStartTime() == null ? "" : rev.getStartTime().format(TIME),
                    rev == null || rev.getEndTime() == null ? "" : rev.getEndTime().format(TIME),
                    rev == null || rev.getDurationDays() == null ? "" : String.valueOf(rev.getDurationDays()),
                    rev == null ? "" : (OFF_CAMPUS_YES.equals(rev.getOffCampus()) ? "离校" : "不离校"),
                    rev == null || rev.getDepartureTime() == null ? "" : rev.getDepartureTime().format(TIME),
                    rev == null || rev.getPlannedReturnTime() == null ? "" : rev.getPlannedReturnTime().format(TIME),
                    rev == null ? "" : rev.getDestination(),
                    statusLabel(r.getStatus())));
        }
        // 生成成功后再写审计：失败不应留下 SUCCESS 记录
        auditExport(login, from, to, requests.size(), collegeIds);
        return sb.toString();
    }

    /** 状态英文码转中文，导出文件直接可读。 */
    private String statusLabel(String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case "DRAFT" -> "草稿";
            case "PENDING" -> "审批中";
            case "APPROVED" -> "已批准";
            case "REJECTED" -> "已驳回";
            case "RETURNED" -> "退回补充";
            case "REVOKED" -> "已撤销";
            case "ON_LEAVE" -> "休假中";
            case "REFERRED" -> "转休学办理";
            case "COMPLETED" -> "已销假";
            case "ARCHIVED" -> "已归档";
            default -> status;
        };
    }

    /** 一行 CSV：逐字段转义，字段间逗号分隔，行尾 CRLF。 */
    private String csvRow(String... cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                line.append(',');
            }
            line.append(csvCell(cells[i]));
        }
        return line.append("\r\n").toString();
    }

    /**
     * 单元格转义：含逗号、双引号或换行时用双引号包裹，内部双引号翻倍。
     * 以 = + - @ 开头的值前置单引号，防止 Excel 当公式执行。
     */
    private String csvCell(String raw) {
        String v = nvl(raw);
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
            return '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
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

    /** 文件名：请假统计_from_to.csv */
    public String exportFileName(String from, String to) {
        String f = (from == null || from.isBlank()) ? "全部" : from.trim();
        String t = (to == null || to.isBlank()) ? "全部" : to.trim();
        return "请假统计_" + f + "_" + t + ".csv";
    }
}
