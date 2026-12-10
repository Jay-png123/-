package com.leave.approval.service;

import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.AttendanceMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 考勤人员视角：按日期查询职责班级内的批准状态与有效时间。
 * 只返回履职字段，不返回请假原因、审批意见或附件。
 */
@Service
public class AttendanceService {

    private final AttendanceMapper attendanceMapper;
    private final SysUserMapper userMapper;
    private final DataScopeService scopeService;
    private final Clock clock;

    public AttendanceService(AttendanceMapper attendanceMapper, SysUserMapper userMapper,
                             DataScopeService scopeService, Clock clock) {
        this.attendanceMapper = attendanceMapper;
        this.userMapper = userMapper;
        this.scopeService = scopeService;
        this.clock = clock;
    }

    public Map<String, Object> leaves(LoginUser login, String dateStr) {
        SysUser me = requireUser(login);
        if (!scopeService.hasRole(me.getId(), "ATTENDANCE")) {
            throw new BusinessException(403, "仅考勤人员可访问该查询");
        }
        LocalDate date = parseDate(dateStr);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        Set<Long> classIds = scopeService.classIds(me.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        if (classIds.isEmpty()) {
            data.put("items", List.of());
            data.put("total", 0);
            return data;
        }
        List<Map<String, Object>> items = attendanceMapper.selectByClasses(
                new ArrayList<>(classIds), dayStart, dayEnd);
        data.put("items", items);
        data.put("total", items.size());
        return data;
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

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }
}
