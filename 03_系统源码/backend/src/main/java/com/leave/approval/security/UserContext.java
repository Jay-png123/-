package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/** 从请求头解析当前登录用户，线程内提供获取入口。 */
@Component
public class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private final TokenService tokenService;

    public UserContext(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    public void set(LoginUser user) { HOLDER.set(user); }

    public LoginUser current() {
        LoginUser u = HOLDER.get();
        if (u == null) throw new BusinessException(401, "未登录或登录已过期");
        return u;
    }

    public LoginUser resolve(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            var claims = tokenService.verify(token);
            if (claims != null) {
                LoginUser user = new LoginUser(
                        (Long) claims.get("userId"),
                        (String) claims.get("username"),
                        (String) claims.get("role"),
                        Boolean.TRUE.equals(claims.get("mcp")),
                        ((Number) claims.getOrDefault("tokenVersion", 0)).intValue());
                HOLDER.set(user);
                return user;
            }
        }
        return null;
    }

    public void clear() { HOLDER.remove(); }
}
