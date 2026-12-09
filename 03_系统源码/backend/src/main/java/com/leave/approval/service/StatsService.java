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

    private void requireAdmin(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        if (!scopeService.hasRole(me.getId(), "ADMIN")) {
            throw new BusinessException(403, "仅管理员可访问该功能");
        }
    }

    private List<LeaveRequest> load(String from, String to) {
        LambdaQueryWrapper<LeaveRequest> w = new LambdaQueryWrapper<>();
        if (from != null && !from.isBlank()) {
            w.ge(LeaveRequest::getCreatedAt, LocalDate.parse(from.trim()).atStartOfDay());
        }
        if (to != null && !to.isBlank()) {
            w.lt(LeaveRequest::getCreatedAt, LocalDate.parse(to.trim()).plusDays(1).atStartOfDay());
        }
        return requestMapper.selectList(w.orderByDesc(LeaveRequest::getCreatedAt));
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
        requireAdmin(login);
        java.time.LocalDateTime start = (from == null || from.isBlank())
                ? java.time.LocalDateTime.of(2000, 1, 1, 0, 0) : LocalDate.parse(from.trim()).atStartOfDay();
        java.time.LocalDateTime end = (to == null || to.isBlank())
                ? java.time.LocalDateTime.of(2100, 1, 1, 0, 0)
                : LocalDate.parse(to.trim()).plusDays(1).atStartOfDay();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from);
        data.put("to", to);
        Map<String, Object> summary = statsMapper.summary(start, end);
        data.put("total", summary == null ? 0 : ((Number) summary.getOrDefault("total", 0)).intValue());
        data.put("totalDays", summary == null ? 0 : ((Number) summary.getOrDefault("totalDays", 0)).intValue());
        data.put("byStatus", statsMapper.countByStatus(start, end));
        data.put("byType", statsMapper.countByType(start, end));
        data.put("byClass", statsMapper.countByClass(start, end));
        return data;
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
        requireAdmin(login);
        List<LeaveRequest> requests = load(from, to);
        Map<Long, LeaveRequestRevision> revs = revisionsOf(requests);
        auditExport(login, from, to, requests.size());
        StringBuilder sb = new StringBuilder();
        sb.append("单号\t学生\t班级\t假别\t开始时间\t结束时间\t天数\t状态\n");
        for (LeaveRequest r : requests) {
            LeaveRequestRevision rev = revs.get(r.getId());
            sb.append(nvl(r.getRequestNo())).append('\t');
            sb.append(rev == null ? "" : nvl(rev.getStudentNameSnapshot())).append('\t');
            sb.append(rev == null ? "" : nvl(rev.getClassNameSnapshot())).append('\t');
            sb.append(rev == null ? "" : nvl(rev.getLeaveTypeNameSnapshot())).append('\t');
            sb.append(rev == null ? "" : rev.getStartTime().format(TIME)).append('\t');
            sb.append(rev == null ? "" : rev.getEndTime().format(TIME)).append('\t');
            sb.append(rev == null || rev.getDurationDays() == null ? "" : rev.getDurationDays()).append('\t');
            sb.append(nvl(r.getStatus())).append('\n');
        }
        return sb.toString();
    }

    /** 导出属于“查询/下载/导出留痕”要求的一部分，必须写审计。 */
    private void auditExport(LoginUser login, String from, String to, int rows) {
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
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(java.time.LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }

    private String nvl(String s) {
        return s == null ? "" : s.replace("\t", " ").replace("\n", " ");
    }

    /** 文件名：请假统计_from_to.csv */
    public String exportFileName(String from, String to) {
        String f = (from == null || from.isBlank()) ? "全部" : from.trim();
        String t = (to == null || to.isBlank()) ? "全部" : to.trim();
        return "请假统计_" + f + "_" + t + ".csv";
    }
}
