package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.DormRoom;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.StudentDorm;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.DormRoomMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.StudentDormMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 查寝人员视角：全校学生名册按 区 / 栋 / 层 / 房号 定位检索。
 *
 * <p>范围口径（2026-12-11 确认）：所有查寝账号均可检索全校房间与住宿学生，
 * 仅保留 DORM 角色守卫，不再按 user_building_scope 过滤名单。只返回在不在、
 * 请了什么假、起止时间，不返回请假原因与医疗附件。
 */
@Service
public class DormService {

    private final DormRoomMapper roomMapper;
    private final StudentDormMapper studentDormMapper;
    private final com.leave.approval.mapper.UserClassScopeMapper classScopeMapper;
    private final SysUserMapper userMapper;
    private final OrgClassMapper classMapper;
    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final DataScopeService scopeService;
    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DormService(DormRoomMapper roomMapper, StudentDormMapper studentDormMapper, com.leave.approval.mapper.UserClassScopeMapper classScopeMapper,
                       SysUserMapper userMapper, OrgClassMapper classMapper,
                       LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                       DataScopeService scopeService, AuditLogMapper auditLogMapper,
                       ObjectMapper objectMapper, Clock clock) {
        this.roomMapper = roomMapper;
        this.studentDormMapper = studentDormMapper;
        this.classScopeMapper = classScopeMapper;
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.scopeService = scopeService;
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }

    private LocalDate parseDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) {
            return LocalDate.now(clock);
        }
        try {
            return LocalDate.parse(dateStr.trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException(400, "日期格式应为 yyyy-MM-dd");
        }
    }

    private Long number(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    /** 四级定位筛选项：区、栋、层（全校范围）。 */
    public Map<String, Object> filters(LoginUser login) {
        requireDorm(login);
        List<DormRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<DormRoom>()
                .eq(DormRoom::getEnabled, 1)
                .orderByAsc(DormRoom::getArea).orderByAsc(DormRoom::getBuilding)
                .orderByAsc(DormRoom::getFloorNo));
        Set<String> areas = new LinkedHashSet<>();
        Set<String> buildings = new LinkedHashSet<>();
        Set<Integer> floors = new LinkedHashSet<>();
        for (DormRoom r : rooms) {
            if (r.getArea() != null) areas.add(r.getArea());
            if (r.getBuilding() != null) buildings.add(r.getBuilding());
            if (r.getFloorNo() != null) floors.add(r.getFloorNo());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("areas", new ArrayList<>(areas));
        data.put("buildings", new ArrayList<>(buildings));
        data.put("floors", new ArrayList<>(floors));
        return data;
    }

    /**
     * 全校房间与住宿学生，可按区/栋/层/房号定位，并按学生姓名/学号检索。
     */
    public Map<String, Object> rooms(LoginUser login, String dateStr,
                                     String area, String building, Integer floorNo, String keyword) {
        SysUser me = requireDorm(login);
        LocalDate date = parseDate(dateStr);

        LambdaQueryWrapper<DormRoom> w = new LambdaQueryWrapper<DormRoom>()
                .eq(DormRoom::getEnabled, 1);
        if (area != null && !area.isBlank()) w.eq(DormRoom::getArea, area);
        if (building != null && !building.isBlank()) w.eq(DormRoom::getBuilding, building);
        if (floorNo != null) w.eq(DormRoom::getFloorNo, floorNo);
        List<DormRoom> rooms = roomMapper.selectList(w
                .orderByAsc(DormRoom::getArea).orderByAsc(DormRoom::getBuilding)
                .orderByAsc(DormRoom::getFloorNo).orderByAsc(DormRoom::getRoomNo));

        List<Long> roomIds = rooms.stream().map(DormRoom::getId).toList();
        List<StudentDorm> assignments = roomIds.isEmpty() ? List.of()
                : studentDormMapper.selectList(new LambdaQueryWrapper<StudentDorm>()
                .in(StudentDorm::getRoomId, roomIds));
        List<Long> studentIds = assignments.stream().map(StudentDorm::getStudentId).toList();

        Map<Long, SysUser> users = new HashMap<>();
        if (!studentIds.isEmpty()) {
            for (SysUser u : userMapper.selectBatchIds(studentIds)) {
                users.put(u.getId(), u);
            }
        }
        Map<Long, Long> classByStudent = new HashMap<>();
        if (!studentIds.isEmpty()) {
            for (Map<String, Object> row : classScopeMapper.selectClassIdsByUserIds(studentIds)) {
                Long userId = number(row.get("userId"));
                Long classId = number(row.get("classId"));
                if (userId != null && classId != null) {
                    classByStudent.put(userId, classId);
                }
            }
        }
        Map<Long, OrgClass> classesById = new HashMap<>();
        if (!classByStudent.isEmpty()) {
            for (OrgClass c : classMapper.selectBatchIds(classByStudent.values())) {
                classesById.put(c.getId(), c);
            }
        }
        Map<Long, Map<String, Object>> leaves = leavesOn(date, studentIds);

        String kw = keyword == null ? "" : keyword.trim().toLowerCase();

        int onLeave = 0;
        List<Map<String, Object>> roomItems = new ArrayList<>();
        for (DormRoom room : rooms) {
            List<Map<String, Object>> occupants = new ArrayList<>();
            for (StudentDorm a : assignments) {
                if (!a.getRoomId().equals(room.getId())) {
                    continue;
                }
                SysUser u = users.get(a.getStudentId());
                if (u == null) {
                    continue;
                }
                if (!kw.isEmpty() && !contains(u.getRealName(), kw) && !contains(u.getStudentNo(), kw)) {
                    continue;
                }
                Map<String, Object> info = leaves.get(u.getId());
                boolean leaving = info != null;
                if (leaving) {
                    onLeave++;
                }
                Long classId = classByStudent.get(u.getId());
                OrgClass org = classId == null ? null : classesById.get(classId);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("studentId", u.getId());
                row.put("studentName", u.getRealName());
                row.put("studentNo", u.getStudentNo());
                row.put("className", org == null ? null : org.getName());
                row.put("onLeave", leaving);
                if (leaving) {
                    row.put("requestNo", info.get("requestNo"));
                    row.put("typeName", info.get("typeName"));
                    row.put("startTime", info.get("startTime"));
                    row.put("endTime", info.get("endTime"));
                    row.put("days", info.get("days"));
                }
                occupants.add(row);
            }
            // 关键字检索时，丢弃没有匹配学生的空房间；无关键字时空房间照常展示。
            if (!kw.isEmpty() && occupants.isEmpty()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("roomId", room.getId());
            item.put("area", room.getArea());
            item.put("building", room.getBuilding());
            item.put("floorNo", room.getFloorNo());
            item.put("roomNo", room.getRoomNo());
            item.put("capacity", room.getCapacity());
            item.put("occupants", occupants);
            item.put("onLeaveCount", occupants.stream().filter(o -> Boolean.TRUE.equals(o.get("onLeave"))).count());
            roomItems.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("rooms", roomItems);
        data.put("onLeaveCount", onLeave);
        // 口径放宽为"查寝账号可检索全区/栋/层/房号"，因此每次检索留痕：
        // 只记筛选条件与返回规模，不记关键字原文（可能是学生姓名）、姓名或请假原因。
        auditView(me, date, area, building, floorNo, keyword, roomItems.size(), onLeave);
        return data;
    }

    /** 查寝检索审计：记录谁在什么条件下看了多少房间，不含任何学生个人信息。 */
    private void auditView(SysUser me, LocalDate date, String area, String building, Integer floorNo,
                           String keyword, int rooms, int onLeave) {
        AuditLog log = new AuditLog();
        log.setOperatorId(me == null ? null : me.getId());
        log.setOperatorRoleCode(me == null ? null : me.getRoleCode());
        log.setActionCode("DORM_ROSTER_VIEW");
        log.setTargetType("DORM");
        log.setResult("SUCCESS");
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("date", date.toString());
        detail.put("area", area == null ? "" : area);
        detail.put("building", building == null ? "" : building);
        detail.put("floorNo", floorNo == null ? "" : floorNo);
        detail.put("keywordUsed", keyword != null && !keyword.isBlank());
        detail.put("rooms", rooms);
        detail.put("onLeave", onLeave);
        try {
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(LocalDateTime.now(clock));
        auditLogMapper.insert(log);
    }

    private SysUser requireDorm(LoginUser login) {
        SysUser me = requireUser(login);
        if (!scopeService.roleCodes(me.getId()).contains("DORM")) {
            throw new BusinessException(403, "无权限访问查寝视图");
        }
        return me;
    }

    private boolean contains(String value, String kw) {
        return value != null && value.toLowerCase().contains(kw);
    }

    /**
     * 查寝当日请假状态。口径：{@link com.leave.approval.common.LeaveTimeScope#CHECKIN_DATE}，
     * 按所选日期落在请假起止日期包含区间内判断（日期包含，非时间重叠）。
     */
    private Map<Long, Map<String, Object>> leavesOn(LocalDate date, List<Long> studentIds) {
        Map<Long, Map<String, Object>> result = new HashMap<>();
        if (studentIds.isEmpty()) {
            return result;
        }
        List<LeaveRequest> requests = requestMapper.selectList(new LambdaQueryWrapper<LeaveRequest>()
                .in(LeaveRequest::getStudentId, studentIds)
                .in(LeaveRequest::getStatus, List.of("APPROVED", "ON_LEAVE")));
        if (requests.isEmpty()) {
            return result;
        }
        List<Long> reqIds = requests.stream().map(LeaveRequest::getId).toList();
        List<LeaveRequestRevision> revisions = revisionMapper.selectList(
                new LambdaQueryWrapper<LeaveRequestRevision>()
                        .in(LeaveRequestRevision::getRequestId, reqIds));
        Map<Long, LeaveRequestRevision> current = new HashMap<>();
        for (LeaveRequest r : requests) {
            for (LeaveRequestRevision rev : revisions) {
                if (rev.getRequestId().equals(r.getId())
                        && rev.getRevisionNo().equals(r.getCurrentRevisionNo())) {
                    current.put(r.getId(), rev);
                }
            }
        }
        for (LeaveRequest r : requests) {
            LeaveRequestRevision rev = current.get(r.getId());
            if (rev == null) {
                continue;
            }
            if (date.isBefore(rev.getStartTime().toLocalDate()) || date.isAfter(rev.getEndTime().toLocalDate())) {
                continue;
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("requestNo", r.getRequestNo());
            info.put("typeName", rev.getLeaveTypeNameSnapshot());
            info.put("startTime", rev.getStartTime());
            info.put("endTime", rev.getEndTime());
            info.put("leaveDate", rev.getLeaveDate());
            info.put("periodSlot", rev.getPeriodSlot());
            info.put("days", rev.getDurationDays());
            result.putIfAbsent(r.getStudentId(), info);
        }
        return result;
    }
}
