package com.sfs.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded, process-local tombstones for physically deleted files.
 *
 * <p>10-spec §3.3 distinguishes "owner asks for his own deleted file" (404) from
 * "non-owner asks for a random/foreign id" (403). The project deleted the row,
 * so after {@code DELETE} there is nothing left to tell the two apart; without
 * a DDL change the only option is a best-effort tombstone that remembers the
 * owner of a recently deleted id for a short time.</p>
 *
 * <p>Bounded to {@value #MAX_ENTRIES} ids with a {@value #TTL_MINUTES}-minute
 * TTL. After the TTL (or after a restart/multi-instance hop) the answer
 * degrades to 403. That is the safe direction: it never leaks existence and it
 * never blocks an owner's remaining files.</p>
 */
@Component
public class DeletedFileRegistry {

    private static final int MAX_ENTRIES = 10_000;
    private static final long TTL_MINUTES = 10;
    private static final Duration TTL = Duration.ofMinutes(TTL_MINUTES);

    private final ConcurrentHashMap<Long, Entry> tombstones = new ConcurrentHashMap<>();

    public void record(long fileId, long ownerId) {
        Instant now = Instant.now();
        if (tombstones.size() >= MAX_ENTRIES) {
            tombstones.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
            if (tombstones.size() >= MAX_ENTRIES) {
                tombstones.keySet().stream().findAny().ifPresent(tombstones::remove);
            }
        }
        tombstones.put(fileId, new Entry(ownerId, now.plus(TTL)));
    }

    /** True when {@code userId} owned the recently deleted {@code fileId}. */
    public boolean ownerMatches(long fileId, long userId) {
        Entry entry = tombstones.get(fileId);
        if (entry == null) {
            return false;
        }
        if (!entry.expiresAt().isAfter(Instant.now())) {
            tombstones.remove(fileId, entry);
            return false;
        }
        return entry.ownerId() == userId;
    }

    private record Entry(long ownerId, Instant expiresAt) {
    }
}
