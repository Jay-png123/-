package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.AttentionRules;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.SysUser;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.OrgClass;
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

    public StatsService(SysUserMapper userMapper, DataScopeService scopeService,
                        com.leave.approval.mapper.StatsMapper statsMapper,
                        OrgCollegeMapper collegeMapper, OrgMajorMapper majorMapper,
                        OrgClassMapper classMapper, ScopeMapper scopeMapper,
                        AuditLogMapper auditLogMapper, ObjectMapper objectMapper, Clock clock,
                        AuditService auditService) {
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
        if (scopeService.hasRole(me.getId(), "MANAGER")) {
            List<Long> colleges = new ArrayList<>(scopeService.collegeIds(me.getId()));
            if (colleges.isEmpty()) {
                auditService.denied(me, "STATS_ACCESS", "STATS", null,
                        "学院管理账号未配置学院范围", null);
                throw new BusinessException(403, "学院管理账号未配置学院范围");
            }
            return colleges;
        }
        // 管理员退出统计与导出：账号/角色/组织维护属于系统运维，不能用它顺手带走全校请假数据。
        // 需要运维数字时另设只返回聚合计数、不含个人标识的接口。
        auditService.denied(me, "STATS_ACCESS", "STATS", null,
                "非学院管理账号访问统计被拒绝", null);
        throw new BusinessException(403, "统计与导出仅对学院管理岗位开放");
    }

    private List<Long> statsScope(LoginUser login, Long collegeId) {
        List<Long> allowed = statsScope(login);
        if (collegeId == null) return allowed;
        if (allowed != null && !allowed.contains(collegeId)) {
            throw new BusinessException(403, "所选学院不在授权范围内");
        }
        return List.of(collegeId);
    }

    private LocalDateTime rangeStart(String from) {
        return from == null || from.isBlank() ? LocalDateTime.of(2000, 1, 1, 0, 0) : parseDate(from).atStartOfDay();
    }

    private LocalDateTime rangeEnd(String to) {
        return to == null || to.isBlank() ? LocalDateTime.of(2100, 1, 1, 0, 0) : parseDate(to).plusDays(1).atStartOfDay();
    }

    private LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            throw new BusinessException(400, "日期格式应为 yyyy-MM-dd");
        }
    }

    /** 汇总：状态/假别/专业/班级分布、按日趋势（人次+天数）、总条数与总天数（数据库内聚合）。 */
    public Map<String, Object> stats(LoginUser login, String from, String to,
                                     Long collegeId, Long majorId, Long classId,
                                     String leaveType, String status) {
        List<Long> collegeIds = statsScope(login, collegeId);
        LocalDateTime start = rangeStart(from);
        LocalDateTime end = rangeEnd(to);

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
        data.put("byStatus", statsMapper.countByStatus(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("byType", statsMapper.countByType(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("byCollege", statsMapper.countByCollege(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("byMajor", statsMapper.countByMajor(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("byClass", statsMapper.countByClass(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        // 班级 × 假别交叉分布（热力图数据源）：假别是热力图自身的列维度，
        // 按假别筛选时该维度被压平为单列，热力图失去意义，直接返回空由前端隐藏。
        data.put("heatmap", leaveTypeName == null
                ? statsMapper.countByClassAndType(start, end, collegeIds, classId, majorId, statusCode)
                : List.of());
        // 专业 × 假别：全校/学院视图的热力图。班级级在 400+ 班时读不动，向上卷一层才有意义。
        data.put("heatmapMajor", leaveTypeName == null && majorId == null && classId == null
                ? statsMapper.countByMajorAndType(start, end, collegeIds, statusCode)
                : List.of());
        data.put("trend", statsMapper.countByDay(start, end, collegeIds, classId, majorId, leaveTypeName, statusCode));
        data.put("kpi", buildKpi(collegeIds, classId, majorId, leaveTypeName, statusCode, start, end, total));
        // 与上一等长周期对比：同一套筛选条件只平移时间窗口，回答"这周比上周多还是少"，
        // 而不是只有孤零零的一个绝对数字。
        data.put("compare", buildCompare(from, to, collegeIds, classId, majorId, leaveTypeName, statusCode,
                total, totalDays));
        return data;
    }

    /**
     * 环比：取与 [from, to] 等长、紧邻其前的窗口，用同一套筛选再算一次人次/天数。
     *
     * <p>只算两个可比的标量（人次、天数），不做同比/显著性检验——数据量级下那些指标
     * 既不稳定也不好解释；页面需要的只是"比上期多了还是少了"。
     */
    private Map<String, Object> buildCompare(String from, String to, List<Long> collegeIds, Long classId,
                                             Long majorId, String leaveTypeName, String statusCode,
                                             int total, double totalDays) {
        if (from == null || from.isBlank() || to == null || to.isBlank()) {
            return null;
        }
        LocalDate startDate;
        LocalDate endDate;
        try {
            startDate = parseDate(from);
            endDate = parseDate(to);
        } catch (BusinessException e) {
            return null;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate);
        if (days < 0) {
            return null;
        }
        LocalDate prevTo = startDate.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(days);
        Map<String, Object> prev = statsMapper.summary(prevFrom.atStartOfDay(), prevTo.plusDays(1).atStartOfDay(),
                collegeIds, classId, majorId, leaveTypeName, statusCode);
        int prevTotal = prev == null ? 0 : ((Number) prev.getOrDefault("total", 0)).intValue();
        double prevDays = prev == null ? 0 : ((Number) prev.getOrDefault("totalDays", 0)).doubleValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", prevFrom.format(DATE));
        out.put("to", prevTo.format(DATE));
        out.put("total", prevTotal);
        out.put("totalDays", prevDays);
        out.put("totalDiff", total - prevTotal);
        out.put("daysDiff", Math.round((totalDays - prevDays) * 10) / 10.0);
        return out;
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
    private Map<String, Object> buildKpi(List<Long> collegeIds, Long classId, Long majorId,
                                         String leaveTypeName, String status, java.time.LocalDateTime start,
                                         java.time.LocalDateTime end, int total) {
        Map<String, Object> kpi = new LinkedHashMap<>();
        Map<String, Object> studentRow = statsMapper.countStudents(collegeIds, classId, majorId);
        int students = studentRow == null ? 0 : ((Number) studentRow.getOrDefault("studentCount", 0)).intValue();
        Map<String, Object> onLeaveRow = statsMapper.countOnLeaveNow(collegeIds, classId, majorId, leaveTypeName, status);
        int onLeave = onLeaveRow == null ? 0 : ((Number) onLeaveRow.getOrDefault("onLeave", 0)).intValue();
        Map<String, Object> avgRow = statsMapper.avgApproveHours(start, end, collegeIds, classId, majorId, leaveTypeName, status);
        Double avgHours = avgRow == null || avgRow.get("avgHours") == null
                ? null : Math.round(((Number) avgRow.get("avgHours")).doubleValue() * 10) / 10.0;
        Map<String, Object> onTimeRow = statsMapper.onTimeSummary(collegeIds, classId, majorId, leaveTypeName, status);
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

    /**
     * 关注名单：把"学生请假对比"从学生自查改成教师排查。
     *
     * <p>老师要回答的不是"这个学生比班均多几天"，而是"哪些学生值得我谈一次话、为什么"。
     * 因此这里不输出百分位，而是输出可解释的信号（高频 / 累计偏多 / 周末搭桥 / 碎片化 /
     * 假别集中 / 单次偏长），并附上同班基线，让老师能自己判断信号是否成立。
     *
     * <p>基线用"同班有申请记录的同学"计算：若把从不请假的同学也算进分母，班级越整齐
     * 均值越低，正常请假反而被判为异常。
     *
     * <p>口径与页面其它图表一致，按 {@code created_at}（提交时间）归属区间。
     */
    public Map<String, Object> attention(LoginUser login, String from, String to,
                                         Long collegeId, Long majorId, Long classId, Integer limitParam) {
        List<Long> collegeIds = statsScope(login, collegeId);
        LocalDateTime start = rangeStart(from);
        LocalDateTime end = rangeEnd(to);
        int limit = limitParam == null || limitParam < 1 ? 20 : Math.min(limitParam, 100);

        List<Map<String, Object>> rows = statsMapper.studentAggregates(start, end, collegeIds, classId, majorId);

        // 先按班算基线，再逐人判信号：同一份数据既做参照又做被判断对象，口径不会打架
        Map<Long, AttentionRules.Baseline> baselines = new LinkedHashMap<>();
        Map<Long, List<Map<String, Object>>> byClass = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long cid = num(row.get("classId"));
            if (cid == null) {
                continue;
            }
            byClass.computeIfAbsent(cid, k -> new ArrayList<>()).add(row);
        }
        byClass.forEach((cid, list) -> baselines.put(cid, baselineOf(list)));

        // 假别构成只对"可能命中假别集中"的人（区间内 4 次及以上）取一次，
        // 否则要么整表拉一遍、要么漏掉只命中这一条的学生——两种都会让名单和数字对不上。
        Map<Long, Map<String, Integer>> mix = new LinkedHashMap<>();
        List<Long> mixIds = rows.stream()
                .filter(r -> intOf(r.get("times")) >= 4)
                .map(r -> num(r.get("studentId")))
                .filter(java.util.Objects::nonNull)
                .toList();
        if (!mixIds.isEmpty()) {
            for (Map<String, Object> row : statsMapper.studentTypeMix(start, end, mixIds)) {
                Long sid = num(row.get("studentId"));
                if (sid != null) {
                    mix.computeIfAbsent(sid, k -> new LinkedHashMap<>())
                            .merge(String.valueOf(row.get("typeName")), intOf(row.get("count")), Integer::sum);
                }
            }
        }

        List<Map<String, Object>> flagged = new ArrayList<>();
        Map<String, Integer> signalCount = new LinkedHashMap<>();
        int hit = 0;
        int high = 0;
        for (Map<String, Object> row : rows) {
            int times = intOf(row.get("times"));
            if (times <= 0) {
                continue;
            }
            Long cid = num(row.get("classId"));
            String topType = null;
            int topCount = 0;
            for (Map.Entry<String, Integer> e : mix.getOrDefault(num(row.get("studentId")), Map.of()).entrySet()) {
                if (e.getValue() > topCount) {
                    topType = e.getKey();
                    topCount = e.getValue();
                }
            }
            List<AttentionRules.Signal> signals = AttentionRules.evaluate(
                    times, dblOf(row.get("days")), dblOf(row.get("maxDays")),
                    intOf(row.get("bridgeCount")), intOf(row.get("shortCount")),
                    topType, topCount, baselines.get(cid), "区间内");
            String level = AttentionRules.levelOf(signals);
            if (signals.isEmpty()) {
                continue;
            }
            if ("HIGH".equals(level)) {
                high++;
            }
            hit++;
            for (AttentionRules.Signal s : signals) {
                signalCount.merge(s.code(), 1, Integer::sum);
            }
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("signals", signals);
            item.put("attention", level);
            flagged.add(item);
        }

        // 建议核实优先，其次按天数、次数排序；假别构成已在上面一次取回，这里只补同班基线
        flagged.sort((a, b) -> {
            int c = Integer.compare(rankOf(b.get("attention")), rankOf(a.get("attention")));
            if (c != 0) {
                return c;
            }
            c = Double.compare(dblOf(b.get("days")), dblOf(a.get("days")));
            return c != 0 ? c : Integer.compare(intOf(b.get("times")), intOf(a.get("times")));
        });
        List<Map<String, Object>> top = flagged.size() > limit ? flagged.subList(0, limit) : flagged;

        for (Map<String, Object> item : top) {
            Long cid = num(item.get("classId"));
            AttentionRules.Baseline b = baselines.get(cid);
            Map<String, Object> base = new LinkedHashMap<>();
            base.put("peers", b == null ? 0 : b.peers());
            base.put("avgTimes", b == null ? 0 : round1(b.avgTimes()));
            base.put("avgDays", b == null ? 0 : round1(b.avgDays()));
            base.put("p75Days", b == null ? 0 : round1(b.p75Days()));
            item.put("classBaseline", base);
        }

        List<Map<String, Object>> bySignal = new ArrayList<>();
        signalCount.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .forEach(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", e.getKey());
                    m.put("label", signalLabel(e.getKey()));
                    m.put("count", e.getValue());
                    bySignal.add(m);
                });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from);
        data.put("to", to);
        data.put("totalStudents", rows.stream().filter(r -> intOf(r.get("times")) > 0).count());
        // 三个数字必须自洽：命中 = 建议核实 + 需要留意。
        // 早先 watch 统计的是"所有命中"，前端再把 high 单列，页面上两个数字相加会超过实际人数。
        data.put("hit", hit);
        data.put("high", high);
        data.put("watch", hit - high);
        data.put("bySignal", bySignal);
        data.put("items", top);
        return data;
    }

    private static final java.util.List<String> LEVEL_ORDER = List.of("NORMAL", "WATCH", "HIGH");

    private int rankOf(Object level) {
        return LEVEL_ORDER.indexOf(String.valueOf(level));
    }

    private String signalLabel(String code) {
        return switch (code) {
            case "HIGH_FREQ" -> "高频请假";
            case "HEAVY_DAYS" -> "累计偏多";
            case "BRIDGE" -> "周末搭桥";
            case "FRAGMENT" -> "碎片化请假";
            case "SAME_TYPE" -> "假别集中";
            case "LONG_SINGLE" -> "单次偏长";
            default -> code;
        };
    }

    /** 班级基线：只用有申请记录的学生，75 分位取向上取整位置。 */
    private AttentionRules.Baseline baselineOf(List<Map<String, Object>> rows) {
        List<Double> days = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            int t = intOf(r.get("times"));
            if (t <= 0) {
                continue;
            }
            times.add(t);
            days.add(dblOf(r.get("days")));
        }
        if (times.isEmpty()) {
            return new AttentionRules.Baseline(0, 0, 0, 0);
        }
        double avgTimes = times.stream().mapToInt(Integer::intValue).average().orElse(0);
        double avgDays = days.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        List<Double> sorted = new ArrayList<>(days);
        sorted.sort(Double::compare);
        int idx = (int) Math.ceil(sorted.size() * 0.75) - 1;
        return new AttentionRules.Baseline(avgTimes, avgDays,
                sorted.get(Math.max(0, Math.min(sorted.size() - 1, idx))), times.size());
    }

    private int intOf(Object v) {
        return v instanceof Number n ? n.intValue() : 0;
    }

    private double dblOf(Object v) {
        return v instanceof Number n ? n.doubleValue() : 0d;
    }

    private Long num(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** 个人维度查看留痕：仅记录谁在何时查看了哪个学生的聚合视图。 */    private void auditStudentView(LoginUser login, Long studentId, List<Long> collegeIds) {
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
    public String exportCsv(LoginUser login, String from, String to, Long collegeId, Long majorId,
                            Long classId, String leaveType, String status) {
        List<Long> collegeIds = statsScope(login, collegeId);
        List<Map<String, Object>> rows = statsMapper.exportRows(rangeStart(from), rangeEnd(to), collegeIds,
                classId, majorId, leaveType == null || leaveType.isBlank() ? null : leaveType.trim(),
                status == null || status.isBlank() ? null : status.trim());
        StringBuilder sb = new StringBuilder();
        // BOM 让 Excel 直接按 UTF-8 打开，避免中文乱码
        sb.append('\uFEFF');
        sb.append(csvRow("单号", "学生", "班级", "假别", "开始时间", "结束时间", "时长（天）",
                "离校/不离校", "离校时间", "计划返校时间", "外出地点", "状态"));
        for (Map<String, Object> row : rows) {
            sb.append(csvRow(
                    cell(row, "requestNo"), cell(row, "studentName"), cell(row, "className"), cell(row, "typeName"),
                    cell(row, "startTime"), cell(row, "endTime"), cell(row, "days"),
                    "YES".equals(row.get("offCampus")) ? "离校" : "不离校",
                    cell(row, "departureTime"), cell(row, "plannedReturnTime"), cell(row, "destination"),
                    statusLabel(cell(row, "status"))));
        }
        auditExport(login, from, to, rows.size(), collegeIds);
        return sb.toString();
    }

    private String cell(Map<String, Object> row, String key) {
        return java.util.Objects.toString(row.get(key), "");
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
