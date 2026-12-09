package com.leave.approval.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 纯反射单元测试（不加载 Spring 上下文、不连接数据库）：
 * 确认演示原因加密 Bean 仅在 demo profile 注册，非 demo 上下文不会因缺少演示密钥而创建失败。
 */
class SecurityConfigProfileTest {

    @Test
    void reasonCipherServiceBeanIsScopedToDemoProfile() throws NoSuchMethodException {
        Method method = SecurityConfig.class.getMethod("reasonCipherService", String.class);
        Profile profile = method.getAnnotation(Profile.class);
        assertNotNull(profile, "reasonCipherService Bean 必须标注 @Profile");
        assertArrayEquals(new String[]{"demo"}, profile.value());
    }
}
