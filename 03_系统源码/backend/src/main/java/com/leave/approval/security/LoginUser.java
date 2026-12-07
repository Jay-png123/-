package com.leave.approval.security;

/** 当前登录用户上下文（线程隔离）。 */
public class LoginUser {
    private final Long userId;
    private final String username;
    private final String role;

    public LoginUser(Long userId, String username, String role) {
        this.userId = userId;
        this.username = username;
        this.role = role;
    }

    public Long getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getRole() { return role; }
}
