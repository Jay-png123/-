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
import com.leave.approval.entity.DormRoom;
import com.leave.approval.entity.UserBuildingScope;
import com.leave.approval.entity.UserClassScope;
import com.leave.approval.entity.UserCollegeScope;
import com.leave.approval.mapper.ApprovalRuleMapper;
import com.leave.approval.mapper.DormRoomMapper;
import com.leave.approval.mapper.LeaveTypeMapper;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.SysRoleMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.mapper.SysUserRoleMapper;
import com.leave.approval.mapper.UserBuildingScopeMapper;
import com.leave.approval.mapper.UserClassScopeMapper;
import com.leave.approval.mapper.UserCollegeScopeMapper;
import com.leave.approval.security.LoginUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private final UserBuildingScopeMapper buildingScopeMapper;
    private final OrgClassMapper orgClassMapper;
    private final OrgCollegeMapper orgCollegeMapper;
    private final DormRoomMapper dormRoomMapper;
    private final LeaveTypeMapper leaveTypeMapper;
    private final ApprovalRuleMapper ruleMapper;
    private final DataScopeService scopeService;
    private final Clock clock;

    public OrgAdminService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper,
                           SysRoleMapper roleMapper, UserClassScopeMapper classScopeMapper,
                           UserCollegeScopeMapper collegeScopeMapper, UserBuildingScopeMapper buildingScopeMapper,
                           OrgClassMapper orgClassMapper, OrgCollegeMapper orgCollegeMapper,
                           DormRoomMapper dormRoomMapper, LeaveTypeMapper leaveTypeMapper,
                           ApprovalRuleMapper ruleMapper, DataScopeService scopeService, Clock clock) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.classScopeMapper = classScopeMapper;
        this.collegeScopeMapper = collegeScopeMapper;
        this.buildingScopeMapper = buildingScopeMapper;
        this.orgClassMapper = orgClassMapper;
        this.orgCollegeMapper = orgCollegeMapper;
        this.dormRoomMapper = dormRoomMapper;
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
        List<Long> userIds = users.stream().map(SysUser::getId).toList();
        Map<Long, List<SysUserRole>> linksByUser = new HashMap<>();
        Set<Long> roleIds = new HashSet<>();
        Set<Long> linkIds = new HashSet<>();
        if (!userIds.isEmpty()) {
            for (SysUserRole link : userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                    .in(SysUserRole::getUserId, userIds).orderByAsc(SysUserRole::getId))) {
                linksByUser.computeIfAbsent(link.getUserId(), k -> new ArrayList<>()).add(link);
                roleIds.add(link.getRoleId());
                linkIds.add(link.getId());
            }
        }
        Map<Long, SysRole> rolesById = new HashMap<>();
        if (!roleIds.isEmpty()) {
            for (SysRole role : roleMapper.selectBatchIds(roleIds)) {
                rolesById.put(role.getId(), role);
            }
        }
        Map<Long, List<UserClassScope>> classScopesByLink = new HashMap<>();
        Map<Long, List<UserCollegeScope>> collegeScopesByLink = new HashMap<>();
        Map<Long, List<UserBuildingScope>> buildingScopesByLink = new HashMap<>();
        Set<Long> classIds = new HashSet<>();
        Set<Long> collegeIds = new HashSet<>();
        Set<String> buildings = new HashSet<>();
        if (!linkIds.isEmpty()) {
            for (UserClassScope cs : classScopeMapper.selectList(new LambdaQueryWrapper<UserClassScope>()
                    .in(UserClassScope::getUserRoleId, linkIds))) {
                classScopesByLink.computeIfAbsent(cs.getUserRoleId(), k -> new ArrayList<>()).add(cs);
                classIds.add(cs.getClassId());
            }
            for (UserCollegeScope cg : collegeScopeMapper.selectList(new LambdaQueryWrapper<UserCollegeScope>()
                    .in(UserCollegeScope::getUserRoleId, linkIds))) {
                collegeScopesByLink.computeIfAbsent(cg.getUserRoleId(), k -> new ArrayList<>()).add(cg);
                collegeIds.add(cg.getCollegeId());
            }
            for (UserBuildingScope bs : buildingScopeMapper.selectList(new LambdaQueryWrapper<UserBuildingScope>()
                    .in(UserBuildingScope::getUserRoleId, linkIds))) {
                buildingScopesByLink.computeIfAbsent(bs.getUserRoleId(), k -> new ArrayList<>()).add(bs);
                buildings.add(bs.getBuilding());
            }
        }
        Map<Long, OrgClass> classesById = new HashMap<>();
        if (!classIds.isEmpty()) {
            for (OrgClass c : orgClassMapper.selectBatchIds(classIds)) {
                classesById.put(c.getId(), c);
            }
        }
        Map<Long, OrgCollege> collegesById = new HashMap<>();
        if (!collegeIds.isEmpty()) {
            for (OrgCollege c : orgCollegeMapper.selectBatchIds(collegeIds)) {
                collegesById.put(c.getId(), c);
            }
        }

        for (SysUser u : users) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("realName", u.getRealName());
            m.put("studentNo", u.getStudentNo());
            m.put("enabled", u.getEnabled());

            List<String> roleCodes = new ArrayList<>();
            List<Map<String, Object>> scopes = new ArrayList<>();
            for (SysUserRole link : linksByUser.getOrDefault(u.getId(), List.of())) {
                SysRole role = rolesById.get(link.getRoleId());
                if (role != null) {
                    roleCodes.add(role.getRoleCode());
                }
                for (UserClassScope cs : classScopesByLink.getOrDefault(link.getId(), List.of())) {
                    OrgClass c = classesById.get(cs.getClassId());
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "CLASS");
                    s.put("id", cs.getClassId());
                    s.put("classId", cs.getClassId());
                    s.put("name", c == null ? ("班级#" + cs.getClassId()) : c.getName());
                    scopes.add(s);
                }
                for (UserCollegeScope cg : collegeScopesByLink.getOrDefault(link.getId(), List.of())) {
                    OrgCollege c = collegesById.get(cg.getCollegeId());
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "COLLEGE");
                    s.put("id", cg.getCollegeId());
                    s.put("collegeId", cg.getCollegeId());
                    s.put("name", c == null ? ("学院#" + cg.getCollegeId()) : c.getName());
                    scopes.add(s);
                }
                for (UserBuildingScope bs : buildingScopesByLink.getOrDefault(link.getId(), List.of())) {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "BUILDING");
                    s.put("building", bs.getBuilding());
                    s.put("name", bs.getBuilding());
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
                .le(SysUserRole::getEffectiveFrom, now())
                .and(w -> w.isNull(SysUserRole::getEffectiveTo).or().gt(SysUserRole::getEffectiveTo, now()))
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

    /**
     * 调整账号数据范围：班级 / 学院 / 楼栋三类范围各自先清空旧生效记录，再按多选结果写入。
     * 同一角色可同时挂多个班级、多个学院、多栋楼；传入空集合表示该类范围不设置。
     */
    @Transactional
    public void changeUserScope(LoginUser login, Long userId, List<Long> classIds,
                                List<Long> collegeIds, List<String> buildings) {
        requireAdmin(login);
        SysUserRole link = userRoleMapper.selectOne(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId)
                .orderByAsc(SysUserRole::getId).last("limit 1"));
        if (link == null) {
            throw new BusinessException(409, "该账号尚未分配角色，无法设置数据范围");
        }
        List<Long> classIdList = distinctIds(classIds);
        List<Long> collegeIdList = distinctIds(collegeIds);
        List<String> buildingList = distinctStrings(buildings);
        for (Long cid : classIdList) {
            if (orgClassMapper.selectById(cid) == null) {
                throw new BusinessException(400, "班级不存在");
            }
        }
        for (Long cid : collegeIdList) {
            if (orgCollegeMapper.selectById(cid) == null) {
                throw new BusinessException(400, "学院不存在");
            }
        }
        LocalDateTime closeAt = now().minusSeconds(1);
        classScopeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<UserClassScope>()
                .eq(UserClassScope::getUserRoleId, link.getId())
                .isNull(UserClassScope::getEffectiveTo)
                .set(UserClassScope::getEffectiveTo, closeAt));
        collegeScopeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<UserCollegeScope>()
                .eq(UserCollegeScope::getUserRoleId, link.getId())
                .isNull(UserCollegeScope::getEffectiveTo)
                .set(UserCollegeScope::getEffectiveTo, closeAt));
        buildingScopeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<UserBuildingScope>()
                .eq(UserBuildingScope::getUserRoleId, link.getId())
                .isNull(UserBuildingScope::getEffectiveTo)
                .set(UserBuildingScope::getEffectiveTo, closeAt));
        for (Long cid : classIdList) {
            UserClassScope cs = new UserClassScope();
            cs.setUserRoleId(link.getId());
            cs.setClassId(cid);
            cs.setEffectiveFrom(now());
            cs.setAssignedAt(now());
            classScopeMapper.insert(cs);
        }
        for (Long cid : collegeIdList) {
            UserCollegeScope cg = new UserCollegeScope();
            cg.setUserRoleId(link.getId());
            cg.setCollegeId(cid);
            cg.setEffectiveFrom(now());
            cg.setAssignedAt(now());
            collegeScopeMapper.insert(cg);
        }
        for (String b : buildingList) {
            UserBuildingScope bs = new UserBuildingScope();
            bs.setUserRoleId(link.getId());
            bs.setBuilding(b);
            bs.setEffectiveFrom(now());
            bs.setAssignedAt(now());
            buildingScopeMapper.insert(bs);
        }
    }

    private List<Long> distinctIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<Long> set = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return new ArrayList<>(set);
    }

    private List<String> distinctStrings(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                set.add(v.trim());
            }
        }
        return new ArrayList<>(set);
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
        List<Map<String, Object>> buildings = new ArrayList<>();
        Set<String> seenBuildings = new LinkedHashSet<>();
        for (DormRoom room : dormRoomMapper.selectList(new LambdaQueryWrapper<DormRoom>()
                .eq(DormRoom::getEnabled, 1)
                .orderByAsc(DormRoom::getBuilding))) {
            if (room.getBuilding() != null && seenBuildings.add(room.getBuilding())) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("building", room.getBuilding());
                m.put("name", room.getBuilding());
                buildings.add(m);
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("colleges", colleges);
        data.put("classes", classes);
        data.put("buildings", buildings);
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
        if (minInclusive != null && (minInclusive != 0 && minInclusive != 1)) {
            throw new BusinessException(400, "起始边界标记只能是 0 或 1");
        }
        if (maxInclusive != null && (maxInclusive != 0 && maxInclusive != 1)) {
            throw new BusinessException(400, "结束边界标记只能是 0 或 1");
        }
        if (visibleReason != null && (visibleReason != 0 && visibleReason != 1)) {
            throw new BusinessException(400, "原因可见标记只能是 0 或 1");
        }
        if (enabled != null && (enabled != 0 && enabled != 1)) {
            throw new BusinessException(400, "启用标记只能是 0 或 1");
        }
        // 需求要求审批区间无重叠；保存前拒绝与同版本其他 APPROVAL 规则重叠。
        List<ApprovalRule> others = ruleMapper.selectList(new LambdaQueryWrapper<ApprovalRule>()
                .eq(ApprovalRule::getRuleSetVersion, rule.getRuleSetVersion())
                .eq(ApprovalRule::getRouteKind, "APPROVAL")
                .eq(ApprovalRule::getEnabled, 1)
                .ne(ApprovalRule::getId, id));
        for (ApprovalRule other : others) {
            boolean overlap = (maxDays == null || other.getMinDays() <= maxDays)
                    && (other.getMaxDays() == null || minDays <= other.getMaxDays());
            if (overlap) {
                throw new BusinessException(400, "审批区间与规则 " + other.getId() + " 重叠");
            }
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
