package edu.campus.repair.mapper;

import java.sql.Timestamp;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Serializes automatic scans without holding ticket locks across assignments. */
@Repository
@RequiredArgsConstructor
public class DispatchQueueMapper {
    private final JdbcTemplate jdbc;

    /** Stable keyset cursor for an original submission. */
    public record Entry(long id, Timestamp created, int priority) { }

    /** Hold the named lock on one physical MySQL session while individual orders commit separately. */
    public synchronized void exclusive(Runnable scan) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            if ("H2".equals(connection.getMetaData().getDatabaseProductName())) {
                scan.run();
                return null;
            }
            try (var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("SELECT GET_LOCK(CONCAT('dispatch:',DATABASE()),0)")) {
                    if (!result.next() || result.getInt(1) != 1) {
                        return null;
                    }
                }
                try {
                    scan.run();
                } finally {
                    statement.execute("SELECT RELEASE_LOCK(CONCAT('dispatch:',DATABASE()))");
                }
            }
            return null;
        });
    }

    /** Advance past unmatched work even when a full page has no eligible worker. */
    public List<Entry> page(Timestamp cutoff, Entry after) {
        String cursor = after == null ? "" : " AND (-j.hazard_priority,t.created_at,t.id) > (?,?,?) ";
        return jdbc.query("""
                SELECT t.id,t.created_at,j.hazard_priority FROM dispatch_job j JOIN ticket t ON t.id=j.ticket_id
                WHERE j.state IN ('READY','WAITING') AND j.available_at<=?
                AND t.status='PENDING' AND t.assignee_id IS NULL
                """ + cursor + " ORDER BY j.hazard_priority DESC,t.created_at,t.id LIMIT 20",
                (rs, row) -> new Entry(rs.getLong(1), rs.getTimestamp(2), rs.getInt(3)),
                after == null ? new Object[]{cutoff} : new Object[]{cutoff, -after.priority(), after.created(), after.id()});
    }

    /** Keep transient failures separate from a lack of eligible workers. */
    public void failed(long id, Timestamp cutoff, Timestamp retry, Timestamp later) {
        jdbc.update("""
                UPDATE dispatch_job SET state=CASE WHEN attempts>=4 THEN 'FAILED' ELSE 'READY' END,
                    reason=CASE WHEN attempts>=4 THEN 'FAILED' ELSE reason END,
                    available_at=CASE WHEN attempts=0 THEN ? ELSE ? END,attempts=attempts+1
                WHERE ticket_id=? AND state IN ('READY','WAITING') AND available_at<=?
                """, retry, later, id, cutoff);
    }
}
