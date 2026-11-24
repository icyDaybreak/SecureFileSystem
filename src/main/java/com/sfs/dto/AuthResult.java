package com.sfs.dto;

import com.sfs.security.AuthenticatedUser;

/**
 * Result of a successful credential check (P4-1-fix).
 *
 * <p>Carries the authenticated principal together with the credential
 * generation ("epoch") that was current <em>before</em> the user row was read.
 * {@code SessionAuthManager.signIn} compares it again under the per-user lock
 * and refuses to create a session when the generation changed in between
 * (password change races, R-1).</p>
 *
 * @param user  authenticated principal, never the password hash
 * @param epoch credential generation observed before the user lookup
 */
public record AuthResult(AuthenticatedUser user, long epoch) {
}
