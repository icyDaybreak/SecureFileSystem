package com.sfs.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Database implementation of {@link AuditWriter} (P4-① minimum, broadened in
 * P4-⑤).
 *
 * <p>Writes the nine whitelisted columns of 10-spec §5.2 only. The caller
 * ({@code AuditService} or {@code AuthService}) is responsible for the §5.1
 * action vocabulary and for column-width truncation; this class never reads the
 * request body, Cookie, Authorization header or file content.</p>
 *
 * <p><b>REQUIRES_NEW</b>: audit must survive the rollback of the business
 * transaction that produced a denial. Without it a 403/413 thrown inside an
 * {@code @Transactional} service would also roll back its own audit row, which
 * would silently defeat "拒绝也要留痕".</p>
 *
 * <p>Audit failure never changes the business outcome and never writes user
 * input, SQL or stack traces to the application log: only
 * {@code action/result/class}.</p>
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
    @Transactional(propagation = Propagation.REQUIRES_NEW)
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
