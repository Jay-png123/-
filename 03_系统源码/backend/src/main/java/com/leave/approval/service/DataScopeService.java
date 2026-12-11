package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.SysRole;
import com.leave.approval.entity.SysUser;
import com.leave.approval.entity.SysUserRole;
import com.leave.approval.entity.UserClassScope;
import com.leave.approval.entity.UserCollegeScope;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.SysRoleMapper;
import com.leave.approval.mapper.SysUserRoleMapper;
import com.leave.approval.mapper.UserClassScopeMapper;
import com.leave.approval.mapper.UserCollegeScopeMapper;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据范围解析（目标模型的授权层）。
 *
 * <p>把"用户 → 生效角色 → 生效数据范围"从 {@code sys_user_role / user_class_scope /
 * user_college_scope} 中解析出来，供服务层做对象级授权。角色与范围都带生效区间，
 * 只认当前时刻仍在有效期内的授予，因此历史授权不会继续生效。
 *
 * <p>范围口径（项目负责人 2026-12-09 确认）：辅导员只能处理自己所带班级的申请；
 * 学院领导/院长/党政联席会按学院范围；学生按本人班级。
 */
@Service
public class DataScopeService {

    /** 按班级授权的角色：辅导员。 */
    private static final Set<String> CLASS_SCOPED_ROLES = Set.of("COUNSELOR");
    /** 按学院授权的角色。 */
    private static final Set<String> COLLEGE_SCOPED_ROLES =
            Set.of("COLLEGE_LEADER", "DEAN", "PARTY_COMMITTEE", "ADMIN");

    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final UserClassScopeMapper classScopeMapper;
    private final UserCollegeScopeMapper collegeScopeMapper;
    private final com.leave.approval.mapper.UserBuildingScopeMapper buildingScopeMapper;
    private final OrgClassMapper classMapper;
    private final Clock clock;

    public DataScopeService(SysUserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                            UserClassScopeMapper classScopeMapper,
                            UserCollegeScopeMapper collegeScopeMapper,
                            com.leave.approval.mapper.UserBuildingScopeMapper buildingScopeMapper,
                            OrgClassMapper classMapper, Clock clock) {
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.classScopeMapper = classScopeMapper;
        this.collegeScopeMapper = collegeScopeMapper;
        this.buildingScopeMapper = buildingScopeMapper;
        this.classMapper = classMapper;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 当前时刻仍有效的角色授予（只返回启用的角色）。 */
    public List<RoleGrant> activeGrants(Long userId) {
        LocalDateTime now = now();
        List<SysUserRole> links = userRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>()
                        .eq(SysUserRole::getUserId, userId)
                        .le(SysUserRole::getEffectiveFrom, now)
                        .and(w -> w.isNull(SysUserRole::getEffectiveTo)
                                .or().gt(SysUserRole::getEffectiveTo, now))
                        .orderByAsc(SysUserRole::getId));
        List<RoleGrant> grants = new ArrayList<>();
        for (SysUserRole link : links) {
            SysRole role = roleMapper.selectById(link.getRoleId());
            if (role == null || !Integer.valueOf(1).equals(role.getEnabled())) {
                continue;
            }
            grants.add(new RoleGrant(link.getId(), role.getId(), role.getRoleCode()));
        }
        return grants;
    }

    /** 当前生效的角色编码集合。 */
    public Set<String> roleCodes(Long userId) {
        Set<String> codes = new LinkedHashSet<>();
        for (RoleGrant grant : activeGrants(userId)) {
            codes.add(grant.roleCode());
        }
        return codes;
    }

    public boolean hasRole(Long userId, String roleCode) {
        return roleCodes(userId).contains(roleCode);
    }

    /** 当前生效的班级范围（含学生本人班级）。 */
    public Set<Long> classIds(Long userId) {
        List<RoleGrant> grants = activeGrants(userId);
        if (grants.isEmpty()) {
            return Set.of();
        }
        LocalDateTime now = now();
        List<Long> roleIds = grants.stream().map(RoleGrant::userRoleId).toList();
        List<UserClassScope> scopes = classScopeMapper.selectList(
                new LambdaQueryWrapper<UserClassScope>()
                        .in(UserClassScope::getUserRoleId, roleIds)
                        .le(UserClassScope::getEffectiveFrom, now)
                        .and(w -> w.isNull(UserClassScope::getEffectiveTo)
                                .or().gt(UserClassScope::getEffectiveTo, now)));
        Set<Long> ids = new LinkedHashSet<>();
        for (UserClassScope scope : scopes) {
            ids.add(scope.getClassId());
        }
        return ids;
    }

    /**
     * 主班级：当前生效班级范围中生效顺序的第一条。登录响应与个人中心统一从这里取，
     * 避免两处各自 iterator().next() 导致多班账号两页显示不一致。
     */
    public Long primaryClassId(Long userId) {
        Set<Long> ids = classIds(userId);
        return ids.isEmpty() ? null : ids.iterator().next();
    }

    /** 当前生效的学院范围。 */
    public Set<Long> collegeIds(Long userId) {
        List<RoleGrant> grants = activeGrants(userId);
        if (grants.isEmpty()) {
            return Set.of();
        }
        LocalDateTime now = now();
        List<Long> roleIds = grants.stream().map(RoleGrant::userRoleId).toList();
        List<UserCollegeScope> scopes = collegeScopeMapper.selectList(
                new LambdaQueryWrapper<UserCollegeScope>()
                        .in(UserCollegeScope::getUserRoleId, roleIds)
                        .le(UserCollegeScope::getEffectiveFrom, now)
                        .and(w -> w.isNull(UserCollegeScope::getEffectiveTo)
                                .or().gt(UserCollegeScope::getEffectiveTo, now)));
        Set<Long> ids = new LinkedHashSet<>();
        for (UserCollegeScope scope : scopes) {
            ids.add(scope.getCollegeId());
        }
        return ids;
    }

    /** 当前生效的楼栋范围（查寝人员）。 */
    public Set<String> buildingsOf(Long userId) {
        List<RoleGrant> grants = activeGrants(userId);
        if (grants.isEmpty()) {
            return Set.of();
        }
        LocalDateTime now = now();
        List<Long> roleIds = grants.stream().map(RoleGrant::userRoleId).toList();
        List<com.leave.approval.entity.UserBuildingScope> scopes = buildingScopeMapper.selectList(
                new LambdaQueryWrapper<com.leave.approval.entity.UserBuildingScope>()
                        .in(com.leave.approval.entity.UserBuildingScope::getUserRoleId, roleIds)
                        .le(com.leave.approval.entity.UserBuildingScope::getEffectiveFrom, now)
                        .and(w -> w.isNull(com.leave.approval.entity.UserBuildingScope::getEffectiveTo)
                                .or().gt(com.leave.approval.entity.UserBuildingScope::getEffectiveTo, now)));
        Set<String> buildings = new LinkedHashSet<>();
        for (com.leave.approval.entity.UserBuildingScope scope : scopes) {
            buildings.add(scope.getBuilding());
        }
        return buildings;
    }

    /**
     * 填充用户的运行时视图字段：主要角色、班级范围、学院范围。
     * 学生没有学院范围记录时，由班级反查学院，避免登录响应缺字段。
     */
    public SysUser enrich(SysUser user) {
        if (user == null) {
            return null;
        }
        Set<String> codes = roleCodes(user.getId());
        user.setRoleCode(codes.isEmpty() ? null : codes.iterator().next());
        Long classId = primaryClassId(user.getId());
        user.setClassId(classId);
        Set<Long> colleges = collegeIds(user.getId());
        Long collegeId = colleges.isEmpty() ? null : colleges.iterator().next();
        if (collegeId == null && classId != null) {
            OrgClass org = classMapper.selectById(classId);
            if (org != null) {
                collegeId = org.getCollegeId();
            }
        }
        user.setCollegeId(collegeId);
        return user;
    }

    /**
     * 判断用户是否有权处理某个审批节点。
     * 要求：角色编码与节点快照一致；按角色的数据范围覆盖该申请的班级或学院；节点未指派到其他人。
     */
    public boolean canHandleStep(Long userId, String requiredRoleCode, Long assignedUserId,
                                 Long classId, Long collegeId) {
        if (assignedUserId != null && !assignedUserId.equals(userId)) {
            return false;
        }
        if (!roleCodes(userId).contains(requiredRoleCode)) {
            return false;
        }
        if (CLASS_SCOPED_ROLES.contains(requiredRoleCode)) {
            return classId != null && classIds(userId).contains(classId);
        }
        if (COLLEGE_SCOPED_ROLES.contains(requiredRoleCode)) {
            return collegeId != null && collegeIds(userId).contains(collegeId);
        }
        return false;
    }

    /** 是否该班级的辅导员（销假核验用）。 */
    public boolean isCounselorOf(Long userId, Long classId) {
        return classId != null
                && hasRole(userId, "COUNSELOR")
                && classIds(userId).contains(classId);
    }

    /** 角色授予视图。 */
    public record RoleGrant(Long userRoleId, Long roleId, String roleCode) {
    }

    /** 供服务层判断某角色是否按班级授权。 */
    public static boolean isClassScopedRole(String roleCode) {
        return CLASS_SCOPED_ROLES.contains(roleCode);
    }

    /** 交集判断辅助。 */
    public static boolean intersects(Set<Long> a, Set<Long> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return false;
        }
        Set<Long> small = a.size() <= b.size() ? new HashSet<>(a) : new HashSet<>(b);
        Set<Long> large = a.size() <= b.size() ? b : a;
        for (Long v : small) {
            if (large.contains(v)) {
                return true;
            }
        }
        return false;
    }
}
