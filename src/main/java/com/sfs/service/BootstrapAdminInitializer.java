package com.sfs.service;

import com.sfs.dto.ApiException;
import com.sfs.entity.User;
import com.sfs.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Optional bootstrap administrator (10-spec §8.3).
 *
 * <p>When both {@code sfs.bootstrap-admin.username} and
 * {@code sfs.bootstrap-admin.password} are non-empty and the username does not
 * exist yet, creates an {@code ADMIN}/{@code ACTIVE} account with a
 * BCrypt-cost-10 hash. The password is read only from configuration/environment
 * and is never logged, audited, returned or written to the repository.</p>
 *
 * <p>If either value is blank nothing happens: the system simply has no admin.
 * An invalid configured value fails startup with a message that contains the
 * format rule but never the password itself.</p>
 */
@Component
public class BootstrapAdminInitializer implements ApplicationRunner {

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String STATUS_ACTIVE = "ACTIVE";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final String configuredUsername;
    private final String configuredPassword;

    public BootstrapAdminInitializer(UserMapper userMapper,
                                     PasswordEncoder passwordEncoder,
                                     @Value("${sfs.bootstrap-admin.username:}") String configuredUsername,
                                     @Value("${sfs.bootstrap-admin.password:}") String configuredPassword) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.configuredUsername = configuredUsername;
        this.configuredPassword = configuredPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (isBlank(configuredUsername) || isBlank(configuredPassword)) {
            return;
        }
        String username = configuredUsername.trim().toLowerCase(Locale.ROOT);
        validate(username, configuredPassword);

        if (userMapper.findByUsername(username) != null) {
            return;
        }

        User admin = new User();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode(configuredPassword));
        admin.setRole(ROLE_ADMIN);
        admin.setStatus(STATUS_ACTIVE);
        try {
            userMapper.insert(admin);
        } catch (DuplicateKeyException concurrentStartup) {
            // Another instance won the race; the unique key keeps one admin.
        }
    }

    private static void validate(String username, String password) {
        try {
            AuthService.validateUsername(username);
            AuthService.validatePassword(password);
        } catch (ApiException invalid) {
            // Deliberately excludes both configured values.
            throw new IllegalStateException(
                    "invalid sfs.bootstrap-admin configuration: " + invalid.error().message());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
