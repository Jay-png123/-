package com.leave.approval.security;

/** 当前登录用户上下文（线程隔离）。 */
public class LoginUser {
    private final Long userId;
    private final String username;
    private final String role;
    private final boolean mustChangePassword;
    private final int tokenVersion;

    public LoginUser(Long userId, String username, String role, boolean mustChangePassword) {
        this(userId, username, role, mustChangePassword, 0);
    }

    public LoginUser(Long userId, String username, String role, boolean mustChangePassword,
                     int tokenVersion) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.mustChangePassword = mustChangePassword;
        this.tokenVersion = tokenVersion;
    }

    public LoginUser(Long userId, String username, String role) {
        this(userId, username, role, false, 0);
    }

    public Long getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getRole() { return role; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public int getTokenVersion() { return tokenVersion; }
}
