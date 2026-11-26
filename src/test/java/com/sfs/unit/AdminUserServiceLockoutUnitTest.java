package com.sfs.unit;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiException;
import com.sfs.dto.UpdateUserStatusRequest;
import com.sfs.entity.User;
import com.sfs.mapper.UserMapper;
import com.sfs.security.ActiveSessionRegistry;
import com.sfs.security.AuthenticatedUser;
import com.sfs.service.AdminUserService;
import com.sfs.service.AuditService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P4-6-fix (review L1): the dedicated "last ACTIVE ADMIN" guard must be
 * exercised without touching the shared dev database.
 *
 * <p>The acceptance test can only reach this branch through stale-role tricks:
 * the caller of the normal API is always an ACTIVE admin, so disabling any
 * <em>other</em> admin leaves at least the caller; disabling itself is caught by
 * the self-check first. This unit test supplies the missing precondition
 * directly: the caller is ADMIN by session, the target is the only ACTIVE ADMIN
 * in the database, and {@code countActiveAdmins()} returns 1.</p>
 */
class AdminUserServiceLockoutUnitTest {

    @Test
    void disablingTheOnlyOtherActiveAdminIsRejectedAndAudited() {
        UserMapper users = mock(UserMapper.class);
        ActiveSessionRegistry sessions = mock(ActiveSessionRegistry.class);
        AuditService audit = mock(AuditService.class);
        AdminUserService service = new AdminUserService(users, sessions, audit);

        AuthenticatedUser actor = new AuthenticatedUser(1L, "admin_a", "ADMIN");
        User target = new User();
        target.setId(2L);
        target.setUsername("admin_b");
        target.setRole("ADMIN");
        target.setStatus("ACTIVE");

        when(users.findById(2L)).thenReturn(target);
        when(users.countActiveAdmins()).thenReturn(1L);

        ApiException rejected = assertThrows(ApiException.class,
                () -> service.updateStatus(actor, 2L,
                        new UpdateUserStatusRequest("DISABLED")));

        assertEquals(400, rejected.status());
        assertEquals("VALIDATION_ERROR", rejected.error().code());
        assertEquals("不能禁用最后一个启用的管理员账户", rejected.error().message());
        assertEquals("ACTIVE", target.getStatus(),
                "the last active admin must not be mutated before the 400");
        verify(users, never()).updateStatus(anyLong(), anyString());
        verify(sessions, never()).invalidateAll(anyLong());
        verify(audit).record(eq(actor), eq(AuditActions.USER_STATUS_CHANGE),
                eq(AuditActions.USER), eq("2"), eq(AuditActions.FAILURE), isNull());
    }
}
