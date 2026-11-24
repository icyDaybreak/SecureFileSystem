package com.sfs.mapper;

import com.sfs.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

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
}
