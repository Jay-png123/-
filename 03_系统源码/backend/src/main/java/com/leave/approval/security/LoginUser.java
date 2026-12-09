package com.leave.approval.security;

/** 当前登录用户上下文（线程隔离）。 */
public class LoginUser {
    private final Long userId;
    private final String username;
    private final String role;
    private final boolean mustChangePassword;

    public LoginUser(Long userId, String username, String role, boolean mustChangePassword) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.mustChangePassword = mustChangePassword;
    }

    public LoginUser(Long userId, String username, String role) {
        this(userId, username, role, false);
    }

    public Long getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getRole() { return role; }
    public boolean isMustChangePassword() { return mustChangePassword; }
}
