package com.sfs.controller;

import com.sfs.dto.ApiError;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/**
 * Single mapping from HTTP status to the frozen 10-spec §3.2 error code and
 * message. No other class may invent an error body.
 */
final class ApiErrors {

    private ApiErrors() {
    }

    static ApiError forStatus(int status) {
        return switch (status) {
            case 400 -> new ApiError("VALIDATION_ERROR", "请求不合法");
            case 401 -> new ApiError("UNAUTHENTICATED", "未登录或会话已失效");
            case 403 -> new ApiError("FORBIDDEN", "拒绝访问");
            case 404 -> new ApiError("NOT_FOUND", "资源不存在");
            case 409 -> new ApiError("INTEGRITY_FAILURE", "文件完整性校验失败");
            case 413 -> new ApiError("PAYLOAD_TOO_LARGE", "文件超过 10 MB 限制");
            case 429 -> new ApiError("ACCOUNT_LOCKED", "账户已锁定，请 5 分钟后再试");
            default -> new ApiError("INTERNAL_ERROR", "服务器内部错误");
        };
    }

    static ResponseEntity<ApiError> json(int status, ApiError error) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8))
                .body(error);
    }
}
