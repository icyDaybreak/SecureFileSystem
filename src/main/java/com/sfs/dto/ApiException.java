package com.sfs.dto;

/**
 * Business exception carrying a frozen 10-spec §3.2 status + body.
 *
 * <p>The constructor deliberately does not build a message from user input:
 * exception messages can end up in logs, and passwords, SQL fragments and
 * absolute paths must never be logged (10-spec §5.4).</p>
 */
public final class ApiException extends RuntimeException {

    private final int status;
    private final ApiError error;

    public ApiException(int status, ApiError error) {
        super(error.code(), null, false, false);
        this.status = status;
        this.error = error;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, new ApiError("VALIDATION_ERROR", message));
    }

    public static ApiException authenticationFailed() {
        return new ApiException(401, ApiErrors.AUTHENTICATION_FAILED);
    }

    public static ApiException accountLocked() {
        return new ApiException(429, ApiErrors.ACCOUNT_LOCKED);
    }

    public static ApiException unauthenticated() {
        return new ApiException(401, ApiErrors.UNAUTHENTICATED);
    }

    public int status() {
        return status;
    }

    public ApiError error() {
        return error;
    }
}
