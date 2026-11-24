package com.sfs.dto;

/** 201 body of {@code POST /api/auth/register}: no password, no hash (10-spec §3.5.2). */
public record UserCreatedView(long id, String username, String role) {
}
