package com.sfs.mapper;

import com.sfs.audit.AuditLogEntry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Audit query persistence (10-spec §2.4, §3.8.3).
 *
 * <p>Append-only: this mapper exposes SELECT statements only. There is no
 * UPDATE/DELETE for {@code audit_logs} anywhere in the application (I-8). All
 * statements live in {@code src/main/resources/mapper/AuditLogMapper.xml} and
 * use {@code #{}} bind parameters only.</p>
 */
@Mapper
public interface AuditLogMapper {

    long count(@Param("action") String action,
               @Param("actorName") String actorName,
               @Param("actorId") Long actorId,
               @Param("from") LocalDateTime from,
               @Param("to") LocalDateTime to);

    /**
     * Fixed order {@code created_at DESC, id DESC}; the caller supplies a bounded
     * {@code limit} (1-100) and an offset so the page size cannot be chosen by
     * the client beyond the spec.
     */
    List<AuditLogEntry> findPage(@Param("action") String action,
                                 @Param("actorName") String actorName,
                                 @Param("actorId") Long actorId,
                                 @Param("from") LocalDateTime from,
                                 @Param("to") LocalDateTime to,
                                 @Param("limit") int limit,
                                 @Param("offset") long offset);
}
