package nyu.cs6103.courtwatch.audit;

import java.time.OffsetDateTime;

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
}
