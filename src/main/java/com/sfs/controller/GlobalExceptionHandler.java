package com.sfs.controller;

import com.sfs.dto.ApiError;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Translates exceptions thrown by REST controllers into the fixed 10-spec §3.2
 * body. Page controllers are intentionally excluded so HTML pages keep the HTML
 * error page.
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Last-resort handler. Logs the exception class only: messages can contain
     * SQL fragments, absolute paths or user input (10-spec §5.4).
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception exception) {
        log.error("Unhandled REST exception class={}", exception.getClass().getName());
        return ApiErrors.json(500, ApiErrors.forStatus(500));
    }
}
