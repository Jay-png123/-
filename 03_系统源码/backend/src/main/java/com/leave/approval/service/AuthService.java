package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.dto.LoginDto;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.SysUserMapper;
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

    public AuthService(SysUserMapper userMapper, PasswordEncoder passwordEncoder,
                       TokenService tokenService, DataScopeService scopeService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.scopeService = scopeService;
    }

    public Map<String, Object> login(LoginDto dto) {
        SysUser user = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, dto.getUsername()));
        if (user == null || (user.getEnabled() != null && user.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不存在或已停用");
        }
        if (!passwordEncoder.matches(dto.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(401, "账号或密码错误");
        }
        scopeService.enrich(user);
        if (user.getRoleCode() == null) {
            throw new BusinessException(403, "账号未分配生效角色");
        }
        String token = tokenService.issue(user.getId(), user.getUsername(), user.getRoleCode());
        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("realName", user.getRealName());
        result.put("role", user.getRoleCode());
        result.put("classId", user.getClassId());
        result.put("collegeId", user.getCollegeId());
        return result;
    }
}
