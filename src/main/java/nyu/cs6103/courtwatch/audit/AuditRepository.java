package nyu.cs6103.courtwatch.audit;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AuditRepository {

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Callers invoke this inside their own transaction so the audit row commits or rolls back
     * together with the decision it describes.
     */
    public void record(Long actorId, String eventType, String aggregateType, Long aggregateId,
            String details, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO audit_events (actor_id, event_type, aggregate_type, aggregate_id, details, created_at)
                VALUES (:actorId, :eventType, :aggregateType, :aggregateId, :details, :at)
                """)
                .param("actorId", actorId)
                .param("eventType", eventType)
                .param("aggregateType", aggregateType)
                .param("aggregateId", aggregateId)
                .param("details", details)
                .param("at", at)
                .update();
    }

    /** Clears the details (permit numbers, names) of every entry about a deleted account; the entries stay. */
    public void eraseDetails(String aggregateType, long aggregateId) {
        jdbc.sql("UPDATE audit_events SET details = NULL WHERE aggregate_type = :type AND aggregate_id = :id")
                .param("type", aggregateType)
                .param("id", aggregateId)
                .update();
    }

    public record AuditEntry(long id, OffsetDateTime at, String actorName, String actorRole, String eventType,
            String aggregateType, Long aggregateId, String details) {
    }

    /** Newest changes first, with who made them; a null actor means the system did it. */
    public List<AuditEntry> recent(int limit) {
        return jdbc.sql("""
                SELECT e.id, e.created_at, a.full_name, a.role, e.event_type, e.aggregate_type, e.aggregate_id, e.details
                FROM audit_events e LEFT JOIN accounts a ON a.id = e.actor_id
                ORDER BY e.created_at DESC, e.id DESC
                LIMIT :limit
                """)
                .param("limit", limit)
                .query((rs, row) -> new AuditEntry(rs.getLong("id"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("full_name"), rs.getString("role"), rs.getString("event_type"),
                        rs.getString("aggregate_type"), (Long) rs.getObject("aggregate_id"), rs.getString("details")))
                .list();
    }
}
