package com.leave.approval.common;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.slf4j.LoggerFactory.getLogger;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 全局异常映射的 HTTP 层验证（独立 MockMvc，不连接数据库、不触达业务写入）。
 * 覆盖：非法日期时间、缺少必填字段、未预期异常、业务异常既有约定。
 */
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;
    private StubService service;

    @BeforeEach
    void setUp() {
        service = Mockito.mock(StubService.class);
        TestController controller = new TestController(service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    /**
     * 学生"个人 vs 同班"接口按需求 §1.5(2) 返回聚合结果，不再用 403 停用。
     *
     * <p>这里只验证路由与控制器的透传契约（服务层实现由 LeaveServiceTest 覆盖）：
     * 必须 200 且把 current() 交给服务，而不是在控制器里直接抛 403。
     */
    @Test
    void studentComparisonEndpointDelegatesToAggregateService() throws Exception {
        var service = Mockito.mock(com.leave.approval.service.LeaveService.class);
        var userContext = Mockito.mock(com.leave.approval.security.UserContext.class);
        var login = new com.leave.approval.security.LoginUser(9L, "2024000001", "STUDENT");
        Mockito.when(userContext.current()).thenReturn(login);
        Mockito.when(service.myComparison(login)).thenReturn(Map.of("comparable", false, "peerCount", 0));
        MockMvcBuilders.standaloneSetup(new com.leave.approval.controller.LeaveRequestController(service, userContext))
                .setControllerAdvice(new GlobalExceptionHandler()).build()
                .perform(get("/api/requests/mine/comparison"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.comparable").value(false));
        Mockito.verify(service).myComparison(login);
    }

    /** 测试用请求体：time 必填且为 LocalDateTime，name 必填。 */
    static class TestDto {
        @NotNull
        private LocalDateTime time;
        @NotBlank
        private String name;

        public LocalDateTime getTime() { return time; }
        public void setTime(LocalDateTime time) { this.time = time; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    interface StubService {
        void onValid(TestDto dto);
        void onRuntime();
    }

    @RestController
    static class TestController {
        private final StubService service;

        TestController(StubService service) {
            this.service = service;
        }

        @PostMapping("/test/valid")
        public Result<Map<String, Object>> valid(@Valid @RequestBody TestDto dto) {
            service.onValid(dto);
            return Result.ok();
        }

        @GetMapping("/test/runtime")
        public Result<Void> runtime() {
            service.onRuntime();
            return Result.ok();
        }

        @GetMapping("/test/business")
        public Result<Void> business() {
            throw new BusinessException(409, "业务冲突占位");
        }

        @GetMapping("/test/param")
        public Result<Void> param(@RequestParam String q, @RequestParam Long page) {
            return Result.ok();
        }
    }

    @Test
    void invalidDateTimeReturns400GenericWithoutLeakingParserDetail() throws Exception {
        ListAppender<ILoggingEvent> appender = attachAppender();
        // 标记本身放在触发解析失败的 time 非法值上，确保断言能捕获解析器原始值被写回日志的回归
        String body = "{\"time\":\"MARKER_SECRET_BODY\",\"name\":\"x\"}";
        var result = mockMvc.perform(post("/test/valid")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求参数有误，请检查提交内容后重试"))
                .andReturn();

        String response = result.getResponse().getContentAsString();
        assertFalse(response.contains("MARKER_SECRET_BODY"));
        assertFalse(response.contains("could not be parsed"));
        assertFalse(response.contains("LocalDateTime"));
        // 解析失败不得触达业务服务，不产生业务写入
        verify(service, never()).onValid(Mockito.any());
        // 服务端日志不得包含请求体中的原始输入标记
        assertFalse(joinLogs(appender).contains("MARKER_SECRET_BODY"));
    }

    @Test
    void missingRequiredFieldReturns400Generic() throws Exception {
        String body = "{\"time\":\"2026-12-08T10:30:00\"}";
        mockMvc.perform(post("/test/valid")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求参数有误，请检查提交内容后重试"));

        verify(service, never()).onValid(Mockito.any());
    }

    @Test
    void unexpectedExceptionReturnsGeneric500WithoutRootCause() throws Exception {
        Mockito.doThrow(new RuntimeException("boom-secret-root-cause"))
                .when(service).onRuntime();

        var result = mockMvc.perform(get("/test/runtime"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("服务器内部错误，请稍后重试"))
                .andReturn();

        String response = result.getResponse().getContentAsString();
        assertFalse(response.contains("boom-secret-root-cause"));
        assertFalse(response.contains("RuntimeException"));
        assertFalse(response.contains("SQL"));
    }

    @Test
    void missingRequiredParameterReturns400Generic() throws Exception {
        mockMvc.perform(get("/test/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求参数有误，请检查提交内容后重试"));
    }

    @Test
    void typeMismatchReturns400GenericWithoutLeakingRawValue() throws Exception {
        ListAppender<ILoggingEvent> appender = attachAppender();
        mockMvc.perform(get("/test/param?q=abc&page=MARKER_SECRET_PARAM"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求参数有误，请检查提交内容后重试"));

        // 服务端日志不得包含类型不匹配参数的原始值
        assertFalse(joinLogs(appender).contains("MARKER_SECRET_PARAM"));
    }

    @Test
    void businessExceptionKeepsBusinessCodeAndMapsHttpStatus() throws Exception {
        // 409 业务冲突映射 HTTP 409，body 保留业务 code 与 message。
        mockMvc.perform(get("/test/business"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("业务冲突占位"));
    }

    private static ListAppender<ILoggingEvent> attachAppender() {
        Logger logger = (Logger) getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static String joinLogs(ListAppender<ILoggingEvent> appender) {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(java.util.stream.Collectors.joining("\n"));
    }
}
