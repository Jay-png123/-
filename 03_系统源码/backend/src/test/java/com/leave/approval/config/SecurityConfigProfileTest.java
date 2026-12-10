package com.leave.approval.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 纯反射单元测试（不加载 Spring 上下文、不连接数据库）：
 * 原因加密 Bean 必须在所有 profile 注册，不能再依赖 demo profile。
 */
class SecurityConfigProfileTest {

    @Test
    void reasonCipherServiceBeanIsRegisteredInAllProfiles() throws NoSuchMethodException {
        Method method = SecurityConfig.class.getMethod("reasonCipherService", String.class);
        Profile profile = method.getAnnotation(Profile.class);
        assertNull(profile, "reasonCipherService 不能限定在 demo profile，否则生产环境无法提交申请");
    }
}
