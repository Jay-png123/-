package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.DormRoom;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.StudentDorm;
import com.leave.approval.entity.SysUser;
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
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 查寝人员视角：按楼栋—房间查看当晚谁请假不在宿舍。
 *
 * <p>数据范围来自 user_building_scope：只能看到自己负责楼栋的房间与住宿学生，
 * 不返回请假原因、不返回医疗附件，只返回"在不在、请了什么假、起止时间"。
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
    private final Clock clock;

    public DormService(DormRoomMapper roomMapper, StudentDormMapper studentDormMapper, com.leave.approval.mapper.UserClassScopeMapper classScopeMapper,
                       SysUserMapper userMapper, OrgClassMapper classMapper,
                       LeaveRequestMapper requestMapper, LeaveRequestRevisionMapper revisionMapper,
                       DataScopeService scopeService, Clock clock) {
        this.roomMapper = roomMapper;
        this.studentDormMapper = studentDormMapper;
        this.classScopeMapper = classScopeMapper;
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.scopeService = scopeService;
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

    /** 我的楼栋下所有房间与住宿学生，并标注当天是否请假。 */
    public Map<String, Object> rooms(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        if (!scopeService.roleCodes(me.getId()).contains("DORM")) {
            throw new BusinessException(403, "无权限访问查寝视图");
        }
        LocalDate date = parseDate(dateStr);
        Set<String> buildings = scopeService.buildingsOf(me.getId());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("buildings", buildings);
        if (buildings.isEmpty()) {
            data.put("rooms", List.of());
            data.put("onLeaveCount", 0);
            return data;
        }

        List<DormRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<DormRoom>()
                .in(DormRoom::getBuilding, buildings)
                .eq(DormRoom::getEnabled, 1)
                .orderByAsc(DormRoom::getBuilding)
                .orderByAsc(DormRoom::getRoomNo));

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
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("roomId", room.getId());
            item.put("building", room.getBuilding());
            item.put("roomNo", room.getRoomNo());
            item.put("capacity", room.getCapacity());
            item.put("occupants", occupants);
            item.put("onLeaveCount", occupants.stream().filter(o -> Boolean.TRUE.equals(o.get("onLeave"))).count());
            roomItems.add(item);
        }

        data.put("rooms", roomItems);
        data.put("onLeaveCount", onLeave);
        return data;
    }

    /**
     * 随机抽查：从职责楼栋的在册住宿学生中随机抽取指定数量，返回抽样名单及请假状态。
     *
     * <p>学生会夜间查寝通常为随机抽查，不固定到某一间房；本方法不替代全量名单，
     * 仅在全量视图之外提供一份可复跑的抽样结果。抽样只在本次会话内随机，不落库。
     *
     * @param sampleSize 期望抽查人数；为空取 5，上限 20，不超过在册总数
     */
    public Map<String, Object> spotCheck(LoginUser login, String dateStr, Integer sampleSize) {
        SysUser me = requireUser(login);
        if (!scopeService.roleCodes(me.getId()).contains("DORM")) {
            throw new BusinessException(403, "无权限访问查寝视图");
        }
        LocalDate date = parseDate(dateStr);
        Set<String> buildings = scopeService.buildingsOf(me.getId());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("buildings", buildings);
        if (buildings.isEmpty()) {
            data.put("total", 0);
            data.put("sampleSize", 0);
            data.put("students", List.of());
            return data;
        }

        List<DormRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<DormRoom>()
                .in(DormRoom::getBuilding, buildings)
                .eq(DormRoom::getEnabled, 1)
                .orderByAsc(DormRoom::getBuilding)
                .orderByAsc(DormRoom::getRoomNo));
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

        List<Map<String, Object>> pool = new ArrayList<>();
        for (StudentDorm a : assignments) {
            SysUser u = users.get(a.getStudentId());
            if (u == null) {
                continue;
            }
            Map<String, Object> info = leaves.get(u.getId());
            boolean leaving = info != null;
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
            pool.add(row);
        }

        int total = pool.size();
        int size = sampleSize == null ? 5 : Math.max(1, Math.min(sampleSize, 20));
        Collections.shuffle(pool);
        List<Map<String, Object>> sample = pool.size() > size ? new ArrayList<>(pool.subList(0, size)) : pool;

        data.put("total", total);
        data.put("sampleSize", sample.size());
        data.put("students", sample);
        return data;
    }

    private Map<Long, Map<String, Object>> leavesOn(LocalDate date, List<Long> studentIds) {        Map<Long, Map<String, Object>> result = new HashMap<>();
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
            info.put("offCampus", rev.getOffCampus());
            info.put("departureTime", rev.getDepartureTime());
            info.put("plannedReturnTime", rev.getPlannedReturnTime());
            info.put("destination", rev.getDestination());
            info.put("days", rev.getDurationDays());
            result.putIfAbsent(r.getStudentId(), info);
        }
        return result;
    }
}
