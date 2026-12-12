package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.Course;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.OrgMajor;
import com.leave.approval.entity.SysRole;
import com.leave.approval.entity.SysUser;
import com.leave.approval.entity.SysUserRole;
import com.leave.approval.mapper.CourseMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.OrgMajorMapper;
import com.leave.approval.mapper.SysRoleMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.mapper.SysUserRoleMapper;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.TokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 个人中心：查看本人信息与数据范围、修改密码。
 *
 * <p>信息只返回本人可见内容，范围来自 user_class_scope / user_college_scope /
 * user_building_scope 与本人承担的课程，不返回他人数据。
 */
@Service
public class ProfileService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final OrgClassMapper classMapper;
    private final OrgCollegeMapper collegeMapper;
    private final OrgMajorMapper majorMapper;
    private final CourseMapper courseMapper;
    private final DataScopeService scopeService;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public ProfileService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                          OrgClassMapper classMapper, OrgCollegeMapper collegeMapper, OrgMajorMapper majorMapper,
                          CourseMapper courseMapper,
                          DataScopeService scopeService, PasswordEncoder passwordEncoder,
                          TokenService tokenService) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.classMapper = classMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.courseMapper = courseMapper;
        this.scopeService = scopeService;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return me;
    }

    private Long number(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    /** 本人信息 + 角色 + 数据范围 + 承担课程。 */
    public Map<String, Object> me(LoginUser login) {
        SysUser me = requireUser(login);

        List<String> roleCodes = new ArrayList<>();
        List<String> roleNames = new ArrayList<>();
        for (DataScopeService.RoleGrant grant : scopeService.activeGrants(me.getId())) {
            SysRole role = roleMapper.selectById(grant.roleId());
            if (role != null) {
                roleCodes.add(role.getRoleCode());
                roleNames.add(role.getRoleName());
            }
        }

        Set<Long> classIds = scopeService.classIds(me.getId());
        List<Map<String, Object>> classes = new ArrayList<>();
        for (Long id : classIds) {
            OrgClass c = classMapper.selectById(id);
            if (c != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", c.getId());
                m.put("name", c.getName());
                m.put("grade", c.getGrade());
                classes.add(m);
            }
        }

        List<Map<String, Object>> colleges = new ArrayList<>();
        for (Long id : scopeService.collegeIds(me.getId())) {
            OrgCollege c = collegeMapper.selectById(id);
            if (c != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", c.getId());
                m.put("name", c.getName());
                colleges.add(m);
            }
        }

        List<Map<String, Object>> courses = new ArrayList<>();
        for (Course c : courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, me.getId())
                .eq(Course::getEnabled, 1)
                .orderByAsc(Course::getWeekday)
                .orderByAsc(Course::getStartPeriod))) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            m.put("classroom", c.getClassroom());
            m.put("weekday", c.getWeekday());
            m.put("startPeriod", c.getStartPeriod());
            m.put("endPeriod", c.getEndPeriod());
            OrgClass org = classMapper.selectById(c.getClassId());
            m.put("className", org == null ? null : org.getName());
            courses.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        // 资料卡展示用：主班级与登录响应走同一口径（DataScopeService.primaryClassId），
        // 多班账号两页不会各取第一个而不一致。
        Long primaryClassId = scopeService.primaryClassId(me.getId());
        Map<String, Object> primaryClass = primaryClassId == null ? null
                : classes.stream().filter(c -> primaryClassId.equals(number(c.get("id")))).findFirst().orElse(null);
        String className = primaryClass == null ? null : (String) primaryClass.get("name");
        String grade = primaryClass == null ? null : String.valueOf(primaryClass.get("grade"));
        String collegeName = colleges.isEmpty() ? null : (String) colleges.get(0).get("name");
        // 学生/辅导员只有班级范围，学院要顺着主班级的 college_id 推出来
        if (collegeName == null && primaryClass != null) {
            Object cid = primaryClass.get("id");
            if (cid instanceof Number n) {
                OrgClass org = classMapper.selectById(n.longValue());
                if (org != null && org.getCollegeId() != null) {
                    OrgCollege c = collegeMapper.selectById(org.getCollegeId());
                    collegeName = c == null ? null : c.getName();
                }
            }
        }
        // 专业同理：顺着主班级的 major_id 取专业名，个人中心要一次说清"谁、哪个院、什么专业"。
        String majorName = null;
        if (primaryClass != null) {
            Object cid = primaryClass.get("id");
            if (cid instanceof Number n) {
                OrgClass org = classMapper.selectById(n.longValue());
                if (org != null && org.getMajorId() != null) {
                    OrgMajor major = majorMapper.selectById(org.getMajorId());
                    majorName = major == null ? null : major.getName();
                }
            }
        }
        data.put("className", className);
        data.put("grade", grade);
        data.put("collegeName", collegeName);
        data.put("majorName", majorName);
        data.put("id", me.getId());
        data.put("username", me.getUsername());
        data.put("realName", me.getRealName());
        data.put("studentNo", me.getStudentNo());
        data.put("phone", me.getPhone());
        data.put("enabled", me.getEnabled());
        data.put("roles", roleCodes);
        data.put("roleNames", roleNames);
        data.put("classes", classes);
        data.put("colleges", colleges);
        data.put("buildings", new LinkedHashSet<>(scopeService.buildingsOf(me.getId())));
        data.put("courses", courses);
        return data;
    }

    /**
     * 修改密码：校验旧密码、长度与“不得与账号/学号相同”。
     *
     * <p>成功后清除“首次登录必须改密”标记，并签发一个新令牌返回给前端，
     * 否则旧令牌仍带 mustChangePassword 标记，会一直被拦在改密页。
     */
    @Transactional
    public String changePassword(LoginUser login, String oldPassword, String newPassword) {
        SysUser me = requireUser(login);
        if (oldPassword == null || oldPassword.isBlank()) {
            throw new BusinessException(400, "请输入原密码");
        }
        if (!passwordEncoder.matches(oldPassword, me.getPasswordHash())) {
            throw new BusinessException(400, "原密码不正确");
        }
        if (newPassword == null || newPassword.trim().length() < 8) {
            throw new BusinessException(400, "新密码至少 8 位");
        }
        String np = newPassword.trim();
        if (np.equals(oldPassword)) {
            throw new BusinessException(400, "新密码不能与原密码相同");
        }
        if (np.equalsIgnoreCase(me.getUsername())
                || (me.getStudentNo() != null && np.equals(me.getStudentNo()))) {
            throw new BusinessException(400, "新密码不能与账号或学号相同");
        }
        SysUser update = new SysUser();
        update.setId(me.getId());
        update.setPasswordHash(passwordEncoder.encode(np));
        update.setMustChangePassword(0);
        int newTokenVersion = (me.getTokenVersion() == null ? 0 : me.getTokenVersion()) + 1;
        update.setTokenVersion(newTokenVersion);
        userMapper.updateById(update);
        return tokenService.issue(me.getId(), me.getUsername(), login.getRole(), false, newTokenVersion);
    }
}
