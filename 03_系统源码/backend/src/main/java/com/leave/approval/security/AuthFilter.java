package com.leave.approval.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/** 登录鉴权过滤器：放行登录接口与静态资源，其余需携带有效令牌。 */
@Component
public class AuthFilter extends OncePerRequestFilter {

    private static final Set<String> WHITE = Set.of(
            "/api/auth/login",
            "/api/types",
            "/error"
    );

    /** 首次登录限制期间仍可访问的接口：查看本人信息与修改密码。 */
    private static final Set<String> PASSWORD_ONLY = Set.of(
            "/api/profile",
            "/api/auth",
            "/api/types",
            "/error"
    );

    private final UserContext userContext;

    public AuthFilter(UserContext userContext) {
        this.userContext = userContext;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean white = WHITE.stream().anyMatch(path::startsWith);
        try {
            if (!white) {
                LoginUser user = userContext.resolve(request);
                if (user == null) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":401,\"message\":\"未登录或登录已过期\"}");
                    return;
                }
                // 首次登录必须先改密码，否则只放行个人中心相关接口
                if (user.isMustChangePassword()
                        && PASSWORD_ONLY.stream().noneMatch(path::startsWith)) {
                    response.setStatus(428);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                            "{\"code\":428,\"message\":\"首次登录请先修改密码\"}");
                    return;
                }
            }
            chain.doFilter(request, response);
        } finally {
            userContext.clear();
        }
    }
}
