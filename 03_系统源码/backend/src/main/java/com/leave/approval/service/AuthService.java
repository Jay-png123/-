package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.dto.LoginDto;
import com.leave.approval.entity.OrgClass;
import com.leave.approval.entity.OrgCollege;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.OrgClassMapper;
import com.leave.approval.mapper.OrgCollegeMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginAttemptService;
import com.leave.approval.security.TokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/** 登录：校验口令后从 sys_user_role / user_*_scope 解析角色与数据范围。 */
@Service
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final DataScopeService scopeService;
    private final OrgClassMapper classMapper;
    private final OrgCollegeMapper collegeMapper;
    private final LoginAttemptService loginAttemptService;

    /** 账号不存在时也跑一次 BCrypt，避免响应时间差被用来枚举账号。 */
    private static final String DUMMY_HASH =
            "$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2";

    public AuthService(SysUserMapper userMapper, PasswordEncoder passwordEncoder,
                       TokenService tokenService, DataScopeService scopeService,
                       OrgClassMapper classMapper, OrgCollegeMapper collegeMapper,
                       LoginAttemptService loginAttemptService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.scopeService = scopeService;
        this.classMapper = classMapper;
        this.collegeMapper = collegeMapper;
        this.loginAttemptService = loginAttemptService;
    }

    public Map<String, Object> login(LoginDto dto, String clientIp) {
        String account = dto.getUsername() == null ? "" : dto.getUsername().trim();
        String attemptKey = (clientIp == null ? "unknown" : clientIp) + "|"
                + account.toLowerCase(java.util.Locale.ROOT);
        loginAttemptService.assertAllowed(attemptKey);

        SysUser user = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, account).last("limit 1"));
        if (user == null) {
            // 学生可以用学号登录：username 与 student_no 都接受
            user = userMapper.selectOne(
                    new LambdaQueryWrapper<SysUser>().eq(SysUser::getStudentNo, account).last("limit 1"));
        }
        if (user == null) {
            passwordEncoder.matches(dto.getPassword(), DUMMY_HASH);
            loginAttemptService.recordFailure(attemptKey);
            throw new BusinessException(401, "账号或密码错误");
        }
        if (!passwordEncoder.matches(dto.getPassword(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(attemptKey);
            throw new BusinessException(401, "账号或密码错误");
        }
        if (user.getEnabled() != null && user.getEnabled() == 0) {
            // 不区分“停用”和“密码错误”，避免账号枚举。
            loginAttemptService.recordFailure(attemptKey);
            throw new BusinessException(401, "账号或密码错误");
        }
        loginAttemptService.reset(attemptKey);
        scopeService.enrich(user);
        if (user.getRoleCode() == null) {
            throw new BusinessException(403, "账号未分配生效角色");
        }
        boolean mustChange = user.getMustChangePassword() != null && user.getMustChangePassword() == 1;
        int tokenVersion = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
        String token = tokenService.issue(user.getId(), user.getUsername(), user.getRoleCode(),
                mustChange, tokenVersion);
        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("mustChangePassword", mustChange);
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("realName", user.getRealName());
        result.put("role", user.getRoleCode());
        result.put("classId", user.getClassId());
        result.put("collegeId", user.getCollegeId());
        // 学校请假单要求表头带学号、姓名、学院、年级、班级；这里一次返回，前端直接展示
        result.put("studentNo", user.getStudentNo());
        if (user.getClassId() != null) {
            OrgClass org = classMapper.selectById(user.getClassId());
            if (org != null) {
                result.put("className", org.getName());
                result.put("grade", org.getGrade());
                OrgCollege college = collegeMapper.selectById(org.getCollegeId());
                result.put("collegeName", college == null ? null : college.getName());
            }
        }
        return result;
    }
}
