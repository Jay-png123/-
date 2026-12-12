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
    private final AuditService auditService;

    public DormService(DormRoomMapper roomMapper, StudentDormMapper studentDormMapper, com.leave.approval.mapper.UserClassScopeMapper classScopeMapper,
                       SysUserMapper userMapper, OrgClassMapper classMapper,
                       LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                       DataScopeService scopeService, AuditLogMapper auditLogMapper,
                       ObjectMapper objectMapper, Clock clock, AuditService auditService) {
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
        this.auditService = auditService;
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

    /**
     * 四级定位筛选项：区 → 楼栋 → 楼层 → 房间，按层级嵌套返回。
     *
     * <p>返回树形结构而不是扁平数组，前端才能做到"选完区域只列该区域的楼栋、
     * 选完楼栋只列该楼栋的楼层"，避免出现选了 A 区却能筛到 B 区的无效组合。
     */
    public Map<String, Object> filters(LoginUser login) {
        requireDorm(login);
        List<DormRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<DormRoom>()
                .eq(DormRoom::getEnabled, 1)
                .orderByAsc(DormRoom::getArea).orderByAsc(DormRoom::getBuilding)
                .orderByAsc(DormRoom::getFloorNo).orderByAsc(DormRoom::getRoomNo));

        // 区 → 楼栋 → 楼层 → 房间号
        Map<String, Map<String, Object>> areaMap = new LinkedHashMap<>();
        for (DormRoom r : rooms) {
            String area = r.getArea() == null ? "" : r.getArea();
            String building = r.getBuilding() == null ? "" : r.getBuilding();
            Integer floor = r.getFloorNo();
            String room = r.getRoomNo() == null ? "" : r.getRoomNo();

            Map<String, Object> areaItem = areaMap.computeIfAbsent(area, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("area", k);
                m.put("buildings", new LinkedHashMap<String, Map<String, Object>>());
                return m;
            });
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> buildings =
                    (Map<String, Map<String, Object>>) areaItem.get("buildings");
            Map<String, Object> buildingItem = buildings.computeIfAbsent(building, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("building", k);
                m.put("floors", new LinkedHashMap<Integer, Map<String, Object>>());
                return m;
            });
            @SuppressWarnings("unchecked")
            Map<Integer, Map<String, Object>> floors =
                    (Map<Integer, Map<String, Object>>) buildingItem.get("floors");
            Map<String, Object> floorItem = floors.computeIfAbsent(floor, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("floorNo", k);
                m.put("rooms", new ArrayList<String>());
                return m;
            });
            @SuppressWarnings("unchecked")
            List<String> roomList = (List<String>) floorItem.get("rooms");
            if (!roomList.contains(room)) {
                roomList.add(room);
            }
        }

        List<Map<String, Object>> areaItems = new ArrayList<>();
        for (Map<String, Object> areaItem : areaMap.values()) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> buildings =
                    (Map<String, Map<String, Object>>) areaItem.get("buildings");
            List<Map<String, Object>> buildingItems = new ArrayList<>();
            for (Map<String, Object> buildingItem : buildings.values()) {
                @SuppressWarnings("unchecked")
                Map<Integer, Map<String, Object>> floors =
                        (Map<Integer, Map<String, Object>>) buildingItem.get("floors");
                List<Map<String, Object>> floorItems = new ArrayList<>();
                for (Map<String, Object> floorItem : floors.values()) {
                    floorItems.add(floorItem);
                }
                buildingItem.put("floors", floorItems);
                buildingItems.add(buildingItem);
            }
            areaItem.put("buildings", buildingItems);
            areaItems.add(areaItem);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("areas", areaItems);
        return data;
    }

    /**
     * 全校房间与住宿学生，可按区/栋/层/房号定位，并按学生姓名/学号检索。
     */
    public Map<String, Object> rooms(LoginUser login, String dateStr,
                                     String area, String building, Integer floorNo, String roomNo, String keyword) {
        SysUser me = requireDorm(login);
        LocalDate date = parseDate(dateStr);

        LambdaQueryWrapper<DormRoom> w = new LambdaQueryWrapper<DormRoom>()
                .eq(DormRoom::getEnabled, 1);
        if (area != null && !area.isBlank()) w.eq(DormRoom::getArea, area);
        if (building != null && !building.isBlank()) w.eq(DormRoom::getBuilding, building);
        if (floorNo != null) w.eq(DormRoom::getFloorNo, floorNo);
        // 房号为字母数字混合（101a/101b），按模糊匹配检索；房号命中即保留房间，不因屋内学生不匹配姓名关键字而丢弃。
        boolean roomNoUsed = roomNo != null && !roomNo.isBlank();
        if (roomNoUsed) w.like(DormRoom::getRoomNo, roomNo.trim());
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
            // 姓名/学号关键字检索时，丢弃没有匹配学生的空房间；房号定位命中的房间照常保留。
            if (!kw.isEmpty() && !roomNoUsed && occupants.isEmpty()) {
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
        auditView(me, date, area, building, floorNo, roomNoUsed, keyword, roomItems.size(), onLeave);
        return data;
    }

    /** 查寝检索审计：记录谁在什么条件下看了多少房间，不含任何学生个人信息。 */
    private void auditView(SysUser me, LocalDate date, String area, String building, Integer floorNo,
                           boolean roomNoUsed, String keyword, int rooms, int onLeave) {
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
        detail.put("roomNoUsed", roomNoUsed);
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
            auditService.denied(me, "DORM_ROSTER_VIEW", "DORM", null,
                    "非查寝岗位访问查寝视图被拒绝", null);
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
