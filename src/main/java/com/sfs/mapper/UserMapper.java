package com.sfs.mapper;

import com.sfs.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * User persistence. Every statement is defined in
 * {@code src/main/resources/mapper/UserMapper.xml} and uses {@code #{}} bind
 * parameters only (skill red line 1).
 */
@Mapper
public interface UserMapper {

    User findByUsername(@Param("username") String username);

    User findById(@Param("id") long id);

    /** Inserts the row and fills the generated id back into {@code user.id}. */
    int insert(User user);

    int resetLoginFailures(@Param("id") long id);

    int recordLoginFailure(@Param("id") long id,
                           @Param("failedAttempts") int failedAttempts,
                           @Param("lockedUntil") LocalDateTime lockedUntil);

    int updatePasswordHash(@Param("id") long id, @Param("passwordHash") String passwordHash);

    /** Admin enable/disable (10-spec §3.8.2). {@code status} is ACTIVE/DISABLED. */
    int updateStatus(@Param("id") long id, @Param("status") String status);

    /** Used to refuse disabling the last enabled ADMIN (anti-lockout). */
    long countActiveAdmins();

    /**
     * P4-⑦ admin list (10-spec §3.8.1). Read-only and deliberately selects only
     * {@code id, username, role, status, created_at}; the hash/lock columns stay
     * out of the result set entirely.
     */
    List<User> findPage(@Param("limit") int limit, @Param("offset") long offset);

    long countAll();
}
