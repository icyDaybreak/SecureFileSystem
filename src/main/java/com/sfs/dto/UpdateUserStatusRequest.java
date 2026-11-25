package com.sfs.dto;

/**
 * JSON body of {@code PUT/PATCH /api/admin/users/{id}/status} (10-spec §3.8.2).
 *
 * <p>The only accepted values are {@code ACTIVE} and {@code DISABLED}; the
 * status is parsed in the service so an invalid value can be audited before it
 * is rejected.</p>
 */
public record UpdateUserStatusRequest(String status) {
}
