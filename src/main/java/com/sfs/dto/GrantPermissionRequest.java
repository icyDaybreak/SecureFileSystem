package com.sfs.dto;

/**
 * Request body of {@code POST /api/files/{id}/permissions} (10-spec §3.7.1).
 *
 * <p>{@code expiresAt} is an ISO-8601 offset date-time; {@code null}/blank
 * means "no expiry, valid until revoked". It is a {@link String} here so the
 * parsing/validation order (permission type -> expiry -> receiver) stays in the
 * service and malformed JSON never reaches a converter exception with a
 * request echo.</p>
 */
public record GrantPermissionRequest(String granteeUsername, String permission, String expiresAt) {
}
