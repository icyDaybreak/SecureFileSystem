package com.sfs.dto;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/**
 * The only place that maps an HTTP status to the frozen 10-spec §3.2 error code
 * and message. Security entry points, access-denied handlers and REST
 * controllers all use these constants so two branches that must look identical
 * (e.g. unknown user vs. wrong password) serialize to the same bytes.
 */
public final class ApiErrors {

    public static final MediaType JSON = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

    public static final ApiError VALIDATION_ERROR = new ApiError("VALIDATION_ERROR", "请求不合法");
    public static final ApiError UNAUTHENTICATED = new ApiError("UNAUTHENTICATED", "未登录或会话已失效");
    public static final ApiError AUTHENTICATION_FAILED =
            new ApiError("AUTHENTICATION_FAILED", "用户名或口令错误");
    public static final ApiError FORBIDDEN = new ApiError("FORBIDDEN", "拒绝访问");
    /** Frozen §3.3 body for file-level authorization failures. */
    public static final ApiError FILE_FORBIDDEN = new ApiError("FORBIDDEN", "文件不存在或无权访问");
    public static final ApiError NOT_FOUND = new ApiError("NOT_FOUND", "资源不存在");
    public static final ApiError INTEGRITY_FAILURE = new ApiError("INTEGRITY_FAILURE", "文件完整性校验失败");
    public static final ApiError PAYLOAD_TOO_LARGE = new ApiError("PAYLOAD_TOO_LARGE", "文件超过 10 MB 限制");
    public static final ApiError ACCOUNT_LOCKED = new ApiError("ACCOUNT_LOCKED", "账户已锁定，请 5 分钟后再试");
    public static final ApiError INTERNAL_ERROR = new ApiError("INTERNAL_ERROR", "服务器内部错误");

    private ApiErrors() {
    }

    public static ApiError forStatus(int status) {
        return switch (status) {
            case 400 -> VALIDATION_ERROR;
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 409 -> INTEGRITY_FAILURE;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 429 -> ACCOUNT_LOCKED;
            default -> INTERNAL_ERROR;
        };
    }

    public static ResponseEntity<ApiError> json(int status, ApiError error) {
        return ResponseEntity.status(status)
                .contentType(JSON)
                .body(error);
    }
}
