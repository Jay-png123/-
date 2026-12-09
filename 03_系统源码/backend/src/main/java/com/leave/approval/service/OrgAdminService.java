package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.ApprovalRule;
import com.leave.approval.entity.LeaveType;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.SysRole;
import com.leave.approval.entity.SysUser;
import com.leave.approval.entity.SysUserRole;
import com.leave.approval.entity.UserClassScope;
import com.leave.approval.entity.UserCollegeScope;
import com.leave.approval.mapper.ApprovalRuleMapper;
import com.leave.approval.mapper.LeaveTypeMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.SysRoleMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.mapper.SysUserRoleMapper;
import com.leave.approval.mapper.UserClassScopeMapper;
import com.leave.approval.mapper.UserCollegeScopeMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端基础数据维护：账号（角色与数据范围）、假别、审批规则。
 *
 * <p>这些操作会影响授权与审批行为，因此全部要求 ADMIN 角色；写操作失败即整体回滚。
 * 账号的角色与范围仍写入 sys_user_role / user_class_scope / user_college_scope，
 * 不在 sys_user 上冗余，保持与目标模型一致。
 */
@Service
public class OrgAdminService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final UserClassScopeMapper classScopeMapper;
    private final UserCollegeScopeMapper collegeScopeMapper;
    private final OrgClassMapper orgClassMapper;
    private final OrgCollegeMapper orgCollegeMapper;
    private final LeaveTypeMapper leaveTypeMapper;
    private final ApprovalRuleMapper ruleMapper;
    private final DataScopeService scopeService;
    private final Clock clock;

    public OrgAdminService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper,
                           SysRoleMapper roleMapper, UserClassScopeMapper classScopeMapper,
                           UserCollegeScopeMapper collegeScopeMapper, OrgClassMapper orgClassMapper,
                           OrgCollegeMapper orgCollegeMapper, LeaveTypeMapper leaveTypeMapper,
                           ApprovalRuleMapper ruleMapper, DataScopeService scopeService, Clock clock) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.classScopeMapper = classScopeMapper;
        this.collegeScopeMapper = collegeScopeMapper;
        this.orgClassMapper = orgClassMapper;
        this.orgCollegeMapper = orgCollegeMapper;
        this.leaveTypeMapper = leaveTypeMapper;
        this.ruleMapper = ruleMapper;
        this.scopeService = scopeService;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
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

    // ===================== 账号 =====================

    /** 账号列表：附带当前角色与数据范围，便于管理员核对。 */
    public Map<String, Object> listUsers(LoginUser login, Integer pageParam, Integer sizeParam, String keyword) {
        requireAdmin(login);
        int page = pageParam == null || pageParam < 1 ? 1 : pageParam;
        int size = sizeParam == null || sizeParam < 1 ? 20 : Math.min(sizeParam, 100);
        long offset = (long) (page - 1) * size;

        LambdaQueryWrapper<SysUser> countWrapper = new LambdaQueryWrapper<>();
        LambdaQueryWrapper<SysUser> listWrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            countWrapper.and(w -> w.like(SysUser::getUsername, k).or().like(SysUser::getRealName, k));
            listWrapper.and(w -> w.like(SysUser::getUsername, k).or().like(SysUser::getRealName, k));
        }
        long total = userMapper.selectCount(countWrapper);
        List<SysUser> users = userMapper.selectList(listWrapper
                .orderByAsc(SysUser::getId)
                .last("limit " + size + " offset " + offset));

        List<Map<String, Object>> items = new ArrayList<>();
        for (SysUser u : users) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("realName", u.getRealName());
            m.put("studentNo", u.getStudentNo());
            m.put("enabled", u.getEnabled());

            List<SysUserRole> links = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                    .eq(SysUserRole::getUserId, u.getId())
                    .orderByAsc(SysUserRole::getId));
            List<String> roleCodes = new ArrayList<>();
            List<Map<String, Object>> scopes = new ArrayList<>();
            for (SysUserRole link : links) {
                SysRole role = roleMapper.selectById(link.getRoleId());
                if (role != null) {
                    roleCodes.add(role.getRoleCode());
                }
                for (UserClassScope cs : classScopeMapper.selectList(
                        new LambdaQueryWrapper<UserClassScope>().eq(UserClassScope::getUserRoleId, link.getId()))) {
                    OrgClass c = orgClassMapper.selectById(cs.getClassId());
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "CLASS");
                    s.put("name", c == null ? ("班级#" + cs.getClassId()) : c.getName());
                    scopes.add(s);
                }
                for (UserCollegeScope cg : collegeScopeMapper.selectList(
                        new LambdaQueryWrapper<UserCollegeScope>().eq(UserCollegeScope::getUserRoleId, link.getId()))) {
                    OrgCollege c = orgCollegeMapper.selectById(cg.getCollegeId());
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "COLLEGE");
                    s.put("name", c == null ? ("学院#" + cg.getCollegeId()) : c.getName());
                    scopes.add(s);
                }
            }
            m.put("roles", roleCodes);
            m.put("scopes", scopes);
            items.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("page", page);
        data.put("pageSize", size);
        data.put("total", total);
        return data;
    }

    /** 启用/停用账号。 */
    @Transactional
    public void setUserEnabled(LoginUser login, Long userId, Integer enabled) {
        requireAdmin(login);
        if (enabled == null || (enabled != 0 && enabled != 1)) {
            throw new BusinessException(400, "启用状态取值非法");
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("账号不存在");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setEnabled(enabled);
        userMapper.updateById(update);
    }

    /** 调整账号角色（保留原生效起始时间）。 */
    @Transactional
    public void changeUserRole(LoginUser login, Long userId, String roleCode) {
        requireAdmin(login);
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, roleCode).last("limit 1"));
        if (role == null || !Integer.valueOf(1).equals(role.getEnabled())) {
            throw new BusinessException(400, "角色不存在或已停用");
        }
        SysUserRole link = userRoleMapper.selectOne(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId)
                .orderByAsc(SysUserRole::getId).last("limit 1"));
        if (link == null) {
            SysUserRole created = new SysUserRole();
            created.setUserId(userId);
            created.setRoleId(role.getId());
            created.setEffectiveFrom(now());
            created.setAssignedAt(now());
            userRoleMapper.insert(created);
            return;
        }
        SysUserRole update = new SysUserRole();
        update.setId(link.getId());
        update.setRoleId(role.getId());
        userRoleMapper.updateById(update);
    }

    /** 调整账号数据范围：班级范围与学院范围各自先清空再写入。 */
    @Transactional
    public void changeUserScope(LoginUser login, Long userId, Long classId, Long collegeId) {
        requireAdmin(login);
        SysUserRole link = userRoleMapper.selectOne(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId)
                .orderByAsc(SysUserRole::getId).last("limit 1"));
        if (link == null) {
            throw new BusinessException(409, "该账号尚未分配角色，无法设置数据范围");
        }
        if (classId != null && orgClassMapper.selectById(classId) == null) {
            throw new BusinessException(400, "班级不存在");
        }
        if (collegeId != null && orgCollegeMapper.selectById(collegeId) == null) {
            throw new BusinessException(400, "学院不存在");
        }
        classScopeMapper.delete(new LambdaQueryWrapper<UserClassScope>()
                .eq(UserClassScope::getUserRoleId, link.getId()));
        collegeScopeMapper.delete(new LambdaQueryWrapper<UserCollegeScope>()
                .eq(UserCollegeScope::getUserRoleId, link.getId()));
        if (classId != null) {
            UserClassScope cs = new UserClassScope();
            cs.setUserRoleId(link.getId());
            cs.setClassId(classId);
            cs.setEffectiveFrom(now());
            cs.setAssignedAt(now());
            classScopeMapper.insert(cs);
        }
        if (collegeId != null) {
            UserCollegeScope cg = new UserCollegeScope();
            cg.setUserRoleId(link.getId());
            cg.setCollegeId(collegeId);
            cg.setEffectiveFrom(now());
            cg.setAssignedAt(now());
            collegeScopeMapper.insert(cg);
        }
    }

    // ===================== 组织 =====================

    /** 学院与班级列表，供账号范围下拉使用。 */
    public Map<String, Object> listOrg(LoginUser login) {
        requireAdmin(login);
        List<Map<String, Object>> colleges = new ArrayList<>();
        for (OrgCollege c : orgCollegeMapper.selectList(new LambdaQueryWrapper<OrgCollege>().orderByAsc(OrgCollege::getId))) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            colleges.add(m);
        }
        List<Map<String, Object>> classes = new ArrayList<>();
        for (OrgClass c : orgClassMapper.selectList(new LambdaQueryWrapper<OrgClass>()
                .orderByAsc(OrgClass::getCollegeId).orderByAsc(OrgClass::getId))) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            m.put("collegeId", c.getCollegeId());
            classes.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("colleges", colleges);
        data.put("classes", classes);
        return data;
    }

    // ===================== 假别 =====================

    public List<Map<String, Object>> listLeaveTypes(LoginUser login) {
        requireAdmin(login);
        List<LeaveType> types = leaveTypeMapper.selectList(
                new LambdaQueryWrapper<LeaveType>().orderByAsc(LeaveType::getSortNo));
        List<Map<String, Object>> out = new ArrayList<>();
        for (LeaveType t : types) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("code", t.getCode());
            m.put("name", t.getName());
            m.put("needAttachment", t.getNeedAttachment());
            m.put("enabled", t.getEnabled());
            m.put("sortNo", t.getSortNo());
            out.add(m);
        }
        return out;
    }

    @Transactional
    public void setLeaveTypeEnabled(LoginUser login, Long id, Integer enabled) {
        requireAdmin(login);
        if (enabled == null || (enabled != 0 && enabled != 1)) {
            throw new BusinessException(400, "启用状态取值非法");
        }
        LeaveType type = leaveTypeMapper.selectById(id);
        if (type == null) {
            throw new BusinessException("假别不存在");
        }
        LeaveType update = new LeaveType();
        update.setId(id);
        update.setEnabled(enabled);
        leaveTypeMapper.updateById(update);
    }

    // ===================== 审批规则 =====================

    public List<Map<String, Object>> listRules(LoginUser login) {
        requireAdmin(login);
        List<ApprovalRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<ApprovalRule>()
                .orderByAsc(ApprovalRule::getRuleSetVersion)
                .orderByAsc(ApprovalRule::getMinDays));
        List<Map<String, Object>> out = new ArrayList<>();
        for (ApprovalRule r : rules) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("ruleSetVersion", r.getRuleSetVersion());
            m.put("minDays", r.getMinDays());
            m.put("minInclusive", r.getMinInclusive());
            m.put("maxDays", r.getMaxDays());
            m.put("maxInclusive", r.getMaxInclusive());
            m.put("routeKind", r.getRouteKind());
            m.put("targetProcessCode", r.getTargetProcessCode());
            m.put("visibleReason", r.getVisibleReason());
            m.put("visibleAttachment", r.getVisibleAttachment());
            m.put("enabled", r.getEnabled());
            SysRole role = r.getApproverRoleId() == null ? null : roleMapper.selectById(r.getApproverRoleId());
            m.put("approverRoleCode", role == null ? null : role.getRoleCode());
            m.put("approverRoleName", role == null ? null : role.getRoleName());
            out.add(m);
        }
        return out;
    }

    /** 调整审批规则的天数区间与可见性；路线类型与角色不在页面上改，避免误配。 */
    @Transactional
    public void updateRule(LoginUser login, Long id, Integer minDays, Integer minInclusive,
                           Integer maxDays, Integer maxInclusive, Integer visibleReason, Integer enabled) {
        requireAdmin(login);
        ApprovalRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException("审批规则不存在");
        }
        if (minDays == null || minDays < 0) {
            throw new BusinessException(400, "起始天数必须为非负整数");
        }
        if (maxDays != null && maxDays <= minDays) {
            throw new BusinessException(400, "结束天数必须大于起始天数");
        }
        ApprovalRule update = new ApprovalRule();
        update.setId(id);
        update.setMinDays(minDays);
        update.setMinInclusive(minInclusive == null ? 1 : minInclusive);
        update.setMaxDays(maxDays);
        update.setMaxInclusive(maxInclusive == null ? 1 : maxInclusive);
        if (visibleReason != null) {
            update.setVisibleReason(visibleReason);
        }
        if (enabled != null) {
            update.setEnabled(enabled);
        }
        // max_days 需要允许置空（表示无上限），updateById 会忽略 null，这里用条件更新补一次
        ruleMapper.updateById(update);
        if (maxDays == null) {
            ruleMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ApprovalRule>()
                    .eq(ApprovalRule::getId, id)
                    .set(ApprovalRule::getMaxDays, null));
        }
    }
}
