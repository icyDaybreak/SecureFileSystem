package com.sfs.controller;

import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;
import com.sfs.dto.ApiException;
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

/**
 * Translates exceptions thrown by REST controllers into the fixed 10-spec §3.2
 * body. Page controllers are intentionally excluded so HTML pages keep the HTML
 * error page.
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Expected business/auth outcome: status + frozen body, nothing else. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException exception) {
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
            HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<ApiError> handleBadRequest(Exception exception) {
        return ApiErrors.json(400, ApiErrors.VALIDATION_ERROR);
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
}
