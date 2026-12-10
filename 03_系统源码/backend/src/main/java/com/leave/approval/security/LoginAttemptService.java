package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流（单实例内存实现）。
 *
 * <p>按“客户端 IP + 账号”计数，15 分钟内连续失败 5 次后锁定 15 分钟。
 * 多实例部署时应替换为 Redis/网关限流；本实现用于当前单实例演示与答辩环境。
 * 失败信息对外统一为“账号或密码错误”，避免通过提示枚举账号。
 */
@Service
public class LoginAttemptService {

    private static final int MAX_FAILURES = 5;
    private static final long WINDOW_MILLIS = 15 * 60 * 1000L;
    private static final int MAX_KEYS = 10_000;

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginAttemptService(Clock clock) {
        this.clock = clock;
    }

    public void assertAllowed(String key) {
        cleanup();
        Attempt attempt = attempts.get(key);
        if (attempt == null) {
            return;
        }
        long now = clock.millis();
        if (attempt.lockedUntil > now) {
            long seconds = Math.max(1, (attempt.lockedUntil - now) / 1000);
            throw new BusinessException(429, "登录失败次数过多，请 " + seconds + " 秒后再试");
        }
    }

    public void recordFailure(String key) {
        long now = clock.millis();
        attempts.compute(key, (k, old) -> {
            Attempt attempt = old == null ? new Attempt() : old;
            if (attempt.firstFailureAt == 0 || now - attempt.firstFailureAt > WINDOW_MILLIS) {
                attempt.firstFailureAt = now;
                attempt.failures = 0;
            }
            attempt.failures++;
            if (attempt.failures >= MAX_FAILURES) {
                attempt.lockedUntil = now + WINDOW_MILLIS;
            }
            return attempt;
        });
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    private void cleanup() {
        if (attempts.size() <= MAX_KEYS) {
            return;
        }
        long now = clock.millis();
        Iterator<Map.Entry<String, Attempt>> it = attempts.entrySet().iterator();
        while (it.hasNext()) {
            Attempt attempt = it.next().getValue();
            if (attempt.lockedUntil < now && now - attempt.firstFailureAt > WINDOW_MILLIS) {
                it.remove();
            }
        }
    }

    private static final class Attempt {
        private long firstFailureAt;
        private int failures;
        private long lockedUntil;
    }
}
