package com.sfs.controller;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;
import com.sfs.dto.ApiException;
import com.sfs.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Translates exceptions thrown by REST controllers into the fixed 10-spec §3.2
 * body. Page controllers are intentionally excluded so HTML pages keep the HTML
 * error page.
 *
 * <p>Response negotiation (P4-⑦-fix): when a browser-style request
 * ({@code Accept} contains {@code text/html}) hits an API 403/404/409/413, the
 * answer is the same small HTML page as {@link AppErrorController}; 401
 * redirects to {@code /login}. Requests sending a wildcard or JSON keep the
 * frozen JSON body byte-for-byte.</p>
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final AuditService auditService;

    public GlobalExceptionHandler(AuditService auditService) {
        this.auditService = auditService;
    }

    /** Expected business/auth outcome: status + frozen body, nothing else. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<?> handleApiException(ApiException exception, HttpServletRequest request) {
        if (AppErrorController.wantsHtml(request)) {
            if (exception.status() == 401) {
                return AppErrorController.redirectToLogin();
            }
            if (isHtmlStatus(exception.status())) {
                return AppErrorController.html(exception.status(), exception.error().message());
            }
        }
        return ApiErrors.json(exception.status(), exception.error());
    }

    /**
     * Malformed JSON, wrong content type or missing scalar parameters are all
     * 400. The exception detail is never logged: it can echo the request body,
     * which contains passwords on login/register.
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<ApiError> handleBadRequest(Exception exception) {
        return ApiErrors.json(400, ApiErrors.VALIDATION_ERROR);
    }

    /**
     * Container-level multipart cap (10-spec §3.6.2): the servlet container can
     * reject the request before the controller reads the bytes. It must still
     * be a §3.2 413 body, never a 500. The rejection is audited because the
     * service-level oversize branch never runs on this path.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleUploadTooLarge(MaxUploadSizeExceededException exception,
                                                  HttpServletRequest request) {
        auditService.recordCurrentActor(AuditActions.FILE_UPLOAD, AuditActions.FILE,
                null, AuditActions.DENIED, AuditActions.OVERSIZE);
        if (AppErrorController.wantsHtml(request)) {
            return AppErrorController.html(413, ApiErrors.PAYLOAD_TOO_LARGE.message());
        }
        return ApiErrors.json(413, ApiErrors.PAYLOAD_TOO_LARGE);
    }

    /**
     * Last-resort handler. Logs the exception class only: messages can contain
     * SQL fragments, absolute paths or user input (10-spec §5.4).
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception exception) {
        log.error("Unhandled REST exception class={}", exception.getClass().getName());
        return ApiErrors.json(500, ApiErrors.INTERNAL_ERROR);
    }

    /** Statuses the card renders as HTML for browser-style API requests. */
    private static boolean isHtmlStatus(int status) {
        return status == 403 || status == 404 || status == 409 || status == 413;
    }
}
