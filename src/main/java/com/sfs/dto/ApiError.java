package com.sfs.dto;

/**
 * Fixed REST error body: {@code code} + {@code message} in this order, with no
 * timestamp, path, trace, SQL or exception field (10-spec §3.2).
 */
public record ApiError(String code, String message) {
}
