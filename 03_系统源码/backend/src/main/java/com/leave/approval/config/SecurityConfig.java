package com.leave.approval.config;

import com.leave.approval.security.AttachmentCipherService;
import com.leave.approval.security.AuthFilter;
import com.leave.approval.security.ReasonCipherService;
import com.leave.approval.security.TokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public TokenService tokenService(@Value("${app.token.secret}") String secret,
                                     @Value("${app.token.expire-hours}") long expireHours) {
        return new TokenService(secret, expireHours);
    }

    /**
     * 原因加密 Bean 在所有 profile 注册；密钥缺失或非法时启动失败关闭，
     * 不允许应用在“能启动但不能提交”的半可用状态下运行。
     */
    @Bean
    public ReasonCipherService reasonCipherService(@Value("${app.reason.key-v1:}") String key) {
        return new ReasonCipherService(key);
    }

    /**
     * 附件静态加密 Bean。未单独配置 {@code app.attachment.key-v1} 时复用原因密钥，
     * 这样现有演示启动脚本无需新增环境变量即可满足“敏感材料加密保存”。
     * 生产环境应使用独立密钥并接入密钥托管。
     */
    @Bean
    public AttachmentCipherService attachmentCipherService(
            @Value("${app.attachment.key-v1:${app.reason.key-v1:}}") String key) {
        return new AttachmentCipherService(key);
    }

    @Value("${app.cors.allowed-origins:http://localhost:5173,http://127.0.0.1:5173}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, AuthFilter authFilter) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(c -> c.configurationSource(corsSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .addFilterBefore(authFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private CorsConfigurationSource corsSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(java.util.Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
