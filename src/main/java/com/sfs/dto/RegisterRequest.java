package com.sfs.dto;

/** JSON body of {@code POST /api/auth/register} (10-spec §3.5.2). */
public record RegisterRequest(String username, String password) {
}
