package com.sfs.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Database implementation of {@link AuditWriter} (P4-① minimum).
 *
 * <p>Only the login actions defined in 10-spec §5.1 are written here:
 * {@code LOGIN_SUCCESS}, {@code LOGIN_FAILURE}, {@code LOGIN_LOCKED}. The task
 * card also names {@code LOGIN_DENIED}, which does not exist in the §5.1 action
 * whitelist or in the {@code audit_logs.action} ENUM, so locked attempts use
 * {@code LOGIN_LOCKED} / {@code result=DENIED} / {@code reason_code=LOCKED}
 * instead of inventing a new enum value.</p>
 *
 * <p>Audit failure never changes the auth outcome and never writes user input,
 * SQL or stack traces to the application log.</p>
 */
@Component
public class DbAuditWriter implements AuditWriter {

    private static final Logger log = LoggerFactory.getLogger(DbAuditWriter.class);

    private static final String INSERT_SQL = """
            INSERT INTO audit_logs
                (actor_id, actor_name, action, resource_type, resource_id,
                 result, source_ip, user_agent, reason_code)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;

    public DbAuditWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void write(AuditEvent event) {
        try {
            jdbcTemplate.update(INSERT_SQL,
                    event.actorId(),
                    event.actorName(),
                    event.action(),
                    event.resourceType(),
                    event.resourceId(),
                    event.result(),
                    event.sourceIp(),
                    event.userAgent(),
                    event.reasonCode());
        } catch (DataAccessException exception) {
            // Deliberately no exception message, SQL, username or token.
            log.warn("audit write failed action={} result={} class={}",
                    event.action(), event.result(), exception.getClass().getSimpleName());
        }
    }
}
