package nyu.cs6103.courtwatch.audit;

import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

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

    public record AuditItem(long id, OffsetDateTime at, String actorName, String eventType, String aggregateType,
            Long aggregateId, String details, String targetName, String venueSlug, LocalDate date, Integer court, String startTime) { }
    public record AuditPage(List<AuditItem> items, int page, int pageSize, long total) { }

    /** Search all history with stable pagination; date filters use the site's New York day. */
    public AuditPage search(String query, String type, LocalDate date, int page) {
        String joins = """
                FROM audit_events e LEFT JOIN accounts a ON a.id = e.actor_id
                LEFT JOIN accounts target ON e.aggregate_type = 'ACCOUNT' AND target.id = e.aggregate_id
                LEFT JOIN reports r ON e.aggregate_type = 'REPORT' AND r.id = e.aggregate_id
                LEFT JOIN confirmed_sessions cs ON e.aggregate_type = 'SESSION' AND cs.id = e.aggregate_id
                LEFT JOIN published_schedules ps ON ps.id = COALESCE(r.schedule_id, cs.schedule_id,
                    CASE WHEN e.aggregate_type = 'SCHEDULE' THEN e.aggregate_id END)
                LEFT JOIN venues v ON v.id = COALESCE(ps.venue_id,
                    CASE WHEN e.aggregate_type = 'VENUE' THEN e.aggregate_id END)
                """;
        String filter = """
                WHERE (:type = '' OR e.aggregate_type = :type)
                AND (lower(e.event_type) LIKE :q OR lower(replace(e.event_type, '_', ' ')) LIKE :q
                    OR lower(COALESCE(a.full_name, 'system')) LIKE :q OR lower(COALESCE(e.details, '')) LIKE :q
                    OR lower(COALESCE(target.full_name, v.name, '')) LIKE :q)
                """ + (date == null ? "" : " AND e.created_at >= :from AND e.created_at < :until");
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var count = jdbc.sql("SELECT count(*) " + joins + filter).param("q", pattern).param("type", type);
        var rows = jdbc.sql("""
                SELECT e.id, e.created_at, a.full_name, e.event_type, e.aggregate_type, e.aggregate_id, e.details,
                    COALESCE(target.full_name, v.name) AS target_name, v.slug, ps.schedule_date,
                    COALESCE(r.court_number, cs.court_number) AS court_number,
                    COALESCE(r.start_time, cs.start_time)::text AS start_time
                """ + joins + filter + " ORDER BY e.created_at DESC, e.id DESC LIMIT 20 OFFSET :offset")
                .param("q", pattern).param("type", type).param("offset", (long) page * 20);
        if (date != null) {
            ZoneId zone = ZoneId.of("America/New_York");
            var from = date.atStartOfDay(zone).toOffsetDateTime();
            var until = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
            count = count.param("from", from).param("until", until);
            rows = rows.param("from", from).param("until", until);
        }
        return new AuditPage(rows.query((rs, n) -> new AuditItem(rs.getLong("id"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("full_name"), rs.getString("event_type"), rs.getString("aggregate_type"),
                (Long) rs.getObject("aggregate_id"), rs.getString("details"), rs.getString("target_name"), rs.getString("slug"),
                rs.getObject("schedule_date", LocalDate.class), rs.getObject("court_number", Integer.class), rs.getString("start_time"))).list(),
                page, 20, count.query(Long.class).single());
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
