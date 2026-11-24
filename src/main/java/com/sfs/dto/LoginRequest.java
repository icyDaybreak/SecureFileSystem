package com.sfs.dto;

/** JSON body of {@code POST /api/auth/login} (10-spec §3.5.3). */
public record LoginRequest(String username, String password) {
}
