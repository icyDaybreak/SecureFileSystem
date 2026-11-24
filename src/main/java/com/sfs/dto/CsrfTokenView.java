package com.sfs.dto;

/** 200 body of {@code GET /api/auth/csrf} (10-spec §3.5.1). */
public record CsrfTokenView(String token, String headerName, String parameterName) {
}
