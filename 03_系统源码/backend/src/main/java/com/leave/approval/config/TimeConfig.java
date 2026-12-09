package com.leave.approval.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 统一时钟：固定 Asia/Shanghai 时区，业务校验与操作时间记录均通过该时钟取得当前时间，
 * 避免依赖 JVM 默认时区；便于测试时替换为固定时钟。
 */
@Configuration
public class TimeConfig {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }
}
