package com.sfs.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/**
 * Principal stored in the session after a successful login. It carries only the
 * id, username and role needed for later authorization; never the password hash.
 */
public record AuthenticatedUser(long id, String username, String role) {

    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
