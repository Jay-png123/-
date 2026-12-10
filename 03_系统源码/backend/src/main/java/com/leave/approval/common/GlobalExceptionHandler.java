package com.leave.approval.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 全局异常映射。
 *
 * 约定：
 * - 业务异常：保持既有行为，HTTP 400，响应体保留业务 code 与业务 message；本切片不改动其状态码语义。
 * - 请求体解析失败（含 LocalDateTime 格式错误）、字段校验失败、参数缺失/类型不匹配：HTTP 400，返回通用、可操作的提示。
 * - 未预期异常：仅记录服务端日志，客户端只收到固定通用 500 文案，不回传 root cause、SQL 或解析器内部消息。
 *
 * 日志安全：服务端日志只记录异常类别、接口路径、安全的字段名或目标类型；
 * 不输出解析异常全文、原始请求体或原始参数值，避免请假原因等个人信息进入日志。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 400 通用提示：不暴露字段名或内部细节，仅提示修正请求。 */
    private static final String BAD_REQUEST_MESSAGE = "请求参数有误，请检查提交内容后重试";

    /** 500 通用提示：固定文案，不携带任何服务端内部信息。 */
    private static final String INTERNAL_ERROR_MESSAGE = "服务器内部错误，请稍后重试";

    /**
     * 业务异常：按业务 code 映射 HTTP 状态，body 保留业务 code 与 message。
     * 401 未登录 / 403 无权限 / 409 资源冲突分别映射对应状态；其余业务校验码仍按 400。
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusiness(BusinessException ex) {
        HttpStatus status = switch (ex.getCode()) {
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            case 409 -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status)
                .body(Result.fail(ex.getCode(), ex.getMessage()));
    }

    /** 接口不存在：404 通用提示。 */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<Result<Void>> handleNotFound(Exception ex) {
        log.warn("接口不存在: 路径={}", currentPath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.fail(404, "请求的接口不存在"));
    }

    /** 请求方法不被支持：405 通用提示。 */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("请求方法不支持: 方法={}, 路径={}", ex.getMethod(), currentPath());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(Result.fail(405, "请求方法不被支持"));
    }

    /** 参数校验失败（@Valid / 约束注解不通过）：400 通用提示，细节仅记服务端日志。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidation(MethodArgumentNotValidException ex) {
        // 仅记录字段名，不回显校验值或约束消息中的输入片段
        log.warn("参数校验失败: 接口路径={}, 字段=[{}]", currentPath(),
                ex.getBindingResult().getFieldErrors().stream()
                        .map(e -> e.getField())
                        .collect(java.util.stream.Collectors.joining(", ")));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(400, BAD_REQUEST_MESSAGE));
    }

    /** 请求体无法读取/解析（含日期时间格式错误、JSON 结构错误）：400 通用提示，不记录原始报文。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        log.warn("请求体解析失败: 接口路径={}", currentPath());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(400, BAD_REQUEST_MESSAGE));
    }

    /** 缺少必填请求参数：400 通用提示，仅记录参数名。 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingParam(MissingServletRequestParameterException ex) {
        log.warn("缺少必填参数: 参数={}, 接口路径={}", ex.getParameterName(), currentPath());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(400, BAD_REQUEST_MESSAGE));
    }

    /** 请求参数类型不匹配：400 通用提示，记录参数名与目标类型，不记录原始参数值。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String targetType = ex.getRequiredType() == null ? "unknown" : ex.getRequiredType().getSimpleName();
        log.warn("请求参数类型不匹配: 参数={}, 目标类型={}, 接口路径={}", ex.getName(), targetType, currentPath());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(400, BAD_REQUEST_MESSAGE));
    }

    /** 未预期异常：仅记录服务端日志，客户端返回固定通用 500 文案。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleOther(Exception ex) {
        log.error("未预期异常", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(500, INTERNAL_ERROR_MESSAGE));
    }

    /** 安全获取当前请求路径；非请求上下文（如异步）返回 unknown。 */
    private static String currentPath() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            return attrs != null && attrs.getRequest() != null
                    ? attrs.getRequest().getRequestURI() : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }
}
