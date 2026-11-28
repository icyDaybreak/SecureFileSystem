package com.sfs.unit;

import com.sfs.audit.AuditWriter;
import com.sfs.dto.ApiException;
import com.sfs.dto.LoginRequest;
import com.sfs.dto.RegisterRequest;
import com.sfs.entity.User;
import com.sfs.mapper.AuditLogMapper;
import com.sfs.mapper.UserMapper;
import com.sfs.security.LoginThrottle;
import com.sfs.security.SessionEpochRegistry;
import com.sfs.service.AuditService;
import com.sfs.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * TC-R02b (P4-1-fix, R-3): a 32-character account must not be reachable by
 * sending the same 32 characters plus extra characters.
 *
 * <p>Before the fix the login path truncated the normalized username to 32
 * characters before the lookup, so {@code <32 chars>x} silently aliased the
 * real account. The lookup must now use the untruncated username and any
 * longer input must be a plain 401.</p>
 */
class UsernameTruncationUnitTest {

    private static final String PASSWORD = "Aa12345678";

    @Test
    void loginWithExtraCharactersDoesNotAliasTheFullLengthAccount() {
        String username32 = "a".repeat(31) + "b";
        String extendedUsername = username32 + "extra";

        UserMapper userMapper = mock(UserMapper.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuditWriter auditWriter = mock(AuditWriter.class);
        AuditLogMapper auditLogMapper = mock(AuditLogMapper.class);
        AuthService authService = new AuthService(userMapper, passwordEncoder,
                new AuditService(auditWriter, auditLogMapper),
                new LoginThrottle(), new SessionEpochRegistry());

        // Register the 32-character account (the persisted username is stored
        // lower-case, exactly 32 characters, as the DB CHECK requires).
        when(userMapper.findByUsername(username32)).thenReturn(null);
        when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
            User inserted = invocation.getArgument(0);
            inserted.setId(1L);
            return 1;
        });
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$stored-hash");
        authService.register(new RegisterRequest(username32, PASSWORD));

        User stored = new User();
        stored.setId(1L);
        stored.setUsername(username32);
        stored.setPasswordHash("$2a$10$stored-hash");
        stored.setRole("USER");
        stored.setStatus("ACTIVE");
        when(userMapper.findByUsername(anyString())).thenAnswer(invocation ->
                username32.equals(invocation.getArgument(0)) ? stored : null);
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        ApiException rejection = assertThrows(ApiException.class,
                () -> authService.authenticate(
                        new LoginRequest(extendedUsername, PASSWORD), "127.0.0.1", "tc-r02b"),
                "the 33-character alias must not log in as the 32-character account");

        assertEquals(401, rejection.status(), "over-long usernames must be a plain 401");
    }
}
