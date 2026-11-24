package com.sfs.dto;

/** JSON body of {@code PUT /api/auth/password} (10-spec §3.5.5). */
public record PasswordChangeRequest(String oldPassword, String newPassword) {
}
