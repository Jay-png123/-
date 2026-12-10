package com.leave.approval.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * 演示用轻量 HMAC-SHA256 签名令牌（自包含，无状态）。
 * 仅用于毕业设计本地演示；生产环境应替换为成熟的 JWT/会话方案。
 *
 * 结构：base64(payload).base64(signature)
 * payload: userId|username|role|mustChangePassword|expireEpochSeconds
 */
public class TokenService {

    private final String secret;
    private final long expireMillis;

    public TokenService(String secret, long expireHours) {
        if (secret == null || secret.isBlank() || secret.length() < 32) {
            throw new IllegalStateException(
                    "令牌密钥缺失或过短：请通过环境变量 APP_TOKEN_SECRET（demo profile 为 DEMO_TOKEN_SECRET）"
                            + "提供至少 32 个字符的随机密钥后再启动");
        }
        this.secret = secret;
        this.expireMillis = expireHours * 3600_000L;
    }

    public String issue(Long userId, String username, String role) {
        return issue(userId, username, role, false, 0);
    }

    /** 签发令牌；mustChangePassword 为 true 时，服务端会拒绝除改密外的业务请求。 */
    public String issue(Long userId, String username, String role, boolean mustChangePassword) {
        return issue(userId, username, role, mustChangePassword, 0);
    }

    /** 签发令牌；tokenVersion 用于改密后让旧令牌失效。 */
    public String issue(Long userId, String username, String role, boolean mustChangePassword,
                        int tokenVersion) {
        long expireAt = System.currentTimeMillis() + expireMillis;
        String payload = userId + "|" + username + "|" + role + "|" + (mustChangePassword ? "1" : "0")
                + "|" + expireAt + "|" + tokenVersion;
        String body = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String sig = sign(body);
        return body + "." + sig;
    }

    /** 校验并解析；非法/过期返回 null。 */
    public Map<String, Object> verify(String token) {
        if (token == null || !token.contains(".")) return null;
        int idx = token.lastIndexOf('.');
        String body = token.substring(0, idx);
        String sig = token.substring(idx + 1);
        if (!sign(body).equals(sig)) return null;
        String payload = new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8);
        String[] parts = payload.split("\\|", 6);
        if (parts.length < 5) return null;
        long expireAt;
        try {
            expireAt = Long.parseLong(parts[4]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (System.currentTimeMillis() > expireAt) return null;
        int tokenVersion = 0;
        if (parts.length == 6) {
            try {
                tokenVersion = Integer.parseInt(parts[5]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return Map.of(
                "userId", Long.parseLong(parts[0]),
                "username", parts[1],
                "role", parts[2],
                "mcp", "1".equals(parts[3]),
                "expireAt", expireAt,
                "tokenVersion", tokenVersion
        );
    }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(key);
            byte[] raw = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("token sign error", e);
        }
    }
}
