package com.sfs.dto;

/** 200 body of login and {@code GET /api/auth/me}: identity only (10-spec §3.5.6). */
public record SessionUserView(String username, String role) {
}
