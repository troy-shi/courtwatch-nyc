package nyu.cs6103.courtwatch.warning;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WarningRepository {

    public record Warning(long id, Long sessionId, Long reportId, long accountId, String type, String status,
            OffsetDateTime createdAt, OffsetDateTime decidedAt, OffsetDateTime appealedAt) {
    }

    /** appealedAt is set once the player has used their one appeal. */
    public record WarningView(long id, String type, String status, LocalDate date, Integer court, String startTime,
            String accountName, OffsetDateTime createdAt, OffsetDateTime decidedAt, String latestExplanation,
            OffsetDateTime appealedAt, String comment, String accountPermit, String venueName, String venueSlug,
            Long sessionId, Long evidenceReportId, String evidenceStatus, boolean acceptedCheckIn,
            OffsetDateTime lastDecisionAt, String decidedByName) {
    }

    /** Statuses that count against a player: confirmed, and confirmed but under appeal. */
    private static final String COUNTS = "status IN ('CONFIRMED', 'APPEALED')";

    private static final String VIEW_SELECT = """
            SELECT w.id, w.warning_type, w.status, w.created_at, w.decided_at, w.appealed_at, w.comment, a.full_name,
                   a.permit_number, v.name AS venue_name, v.slug AS venue_slug, w.session_id,
                   COALESCE(w.report_id, cs.source_report_id) AS evidence_report_id,
                   (SELECT ef.processing_status FROM evidence_files ef
                    WHERE ef.report_id = COALESCE(w.report_id, cs.source_report_id) ORDER BY ef.id LIMIT 1) AS evidence_status,
                   EXISTS (SELECT 1 FROM check_ins ci WHERE ci.session_id = w.session_id
                           AND ci.account_id = w.account_id AND ci.accepted) AS accepted_check_in,
                   COALESCE(w.appeal_decided_at, w.decided_at) AS last_decision_at, da.full_name AS decided_by_name,
                   COALESCE(rp.schedule_date, sp.schedule_date) AS schedule_date,
                   COALESCE(r.court_number, cs.court_number) AS court_number,
                   COALESCE(r.start_time, cs.start_time) AS start_time,
                   (SELECT e.explanation FROM warning_explanations e WHERE e.warning_id = w.id
                    ORDER BY e.submitted_at DESC, e.id DESC LIMIT 1) AS latest_explanation
            FROM warnings w
            JOIN accounts a ON a.id = w.account_id
            LEFT JOIN confirmed_sessions cs ON cs.id = w.session_id
            LEFT JOIN published_schedules sp ON sp.id = cs.schedule_id
            LEFT JOIN reports r ON r.id = w.report_id
            LEFT JOIN published_schedules rp ON rp.id = r.schedule_id
            LEFT JOIN venues v ON v.id = COALESCE(rp.venue_id, sp.venue_id)
            LEFT JOIN accounts da ON da.id = COALESCE(w.appeal_decided_by, w.decided_by)
            """;

    private final JdbcClient jdbc;

    public WarningRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The unique key makes a retried attendance job a no-op instead of a duplicate warning. */
    public boolean insertSessionWarning(long sessionId, long accountId, String type, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO warnings (session_id, account_id, warning_type, created_at)
                VALUES (:sessionId, :accountId, :type, :at)
                ON CONFLICT (session_id, account_id, warning_type) DO NOTHING
                """)
                .param("sessionId", sessionId)
                .param("accountId", accountId)
                .param("type", type)
                .param("at", at)
                .update() == 1;
    }

    /** A warning an administrator gives directly, already decided by them; the player can still appeal it once. */
    public long insertConfirmed(Long reportId, Long sessionId, long accountId, String type, String comment, long adminId, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO warnings (report_id, session_id, account_id, warning_type, comment, status, created_at, decided_at, decided_by)
                VALUES (:reportId, :sessionId, :accountId, :type, :comment, 'CONFIRMED', :at, :at, :adminId)
                ON CONFLICT (report_id, account_id, warning_type) WHERE report_id IS NOT NULL
                DO UPDATE SET status = 'CONFIRMED', comment = :comment, decided_at = :at, decided_by = :adminId
                RETURNING id
                """)
                .param("sessionId", sessionId)
                .param("type", type)
                .param("comment", comment)
                .param("reportId", reportId)
                .param("accountId", accountId)
                .param("adminId", adminId)
                .param("at", at)
                .query(Long.class)
                .single();
    }

    /** Whether this player already has a warning of this type for the same booking or report. */
    public boolean hasSame(Long sessionId, Long reportId, long accountId, String type) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM warnings WHERE account_id = :accountId AND warning_type = :type
                    AND ((:sessionId::bigint IS NOT NULL AND session_id = :sessionId)
                      OR (:reportId::bigint IS NOT NULL AND report_id = :reportId)))
                """)
                .param("accountId", accountId)
                .param("type", type)
                .param("sessionId", sessionId)
                .param("reportId", reportId)
                .query(Boolean.class)
                .single();
    }

    /** A copy of a warning (same booking, report, type and comment) given to another player, already confirmed. */
    public long copyConfirmedTo(long warningId, long accountId, long adminId, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO warnings (report_id, session_id, account_id, warning_type, comment, status, created_at, decided_at, decided_by)
                SELECT report_id, session_id, :accountId, warning_type, comment, 'CONFIRMED', :at, :at, :adminId
                FROM warnings WHERE id = :id
                RETURNING id
                """)
                .param("id", warningId)
                .param("accountId", accountId)
                .param("adminId", adminId)
                .param("at", at)
                .query(Long.class)
                .single();
    }

    public Optional<Long> findAccountId(long warningId) {
        return jdbc.sql("SELECT account_id FROM warnings WHERE id = :id").param("id", warningId).query(Long.class).optional();
    }

    public Optional<Warning> lockById(long id) {
        return jdbc.sql("""
                SELECT id, session_id, report_id, account_id, warning_type, status, created_at, decided_at, appealed_at
                FROM warnings WHERE id = :id FOR UPDATE
                """)
                .param("id", id)
                .query(this::map)
                .optional();
    }

    public void updateStatus(long id, String status) {
        jdbc.sql("UPDATE warnings SET status = :status WHERE id = :id")
                .param("id", id)
                .param("status", status)
                .update();
    }

    public void decide(long id, String status, long adminId, OffsetDateTime at) {
        jdbc.sql("UPDATE warnings SET status = :status, decided_by = :adminId, decided_at = :at WHERE id = :id")
                .param("id", id)
                .param("status", status)
                .param("adminId", adminId)
                .param("at", at)
                .update();
    }

    public void appeal(long id, OffsetDateTime at) {
        jdbc.sql("UPDATE warnings SET status = 'APPEALED', appealed_at = :at WHERE id = :id")
                .param("id", id)
                .param("at", at)
                .update();
    }

    /** The original confirmation time stays, so upholding a warning does not move the start of a reporting pause. */
    public void decideAppeal(long id, String status, long adminId, OffsetDateTime at) {
        jdbc.sql("UPDATE warnings SET status = :status, appeal_decided_by = :adminId, appeal_decided_at = :at WHERE id = :id")
                .param("id", id)
                .param("status", status)
                .param("adminId", adminId)
                .param("at", at)
                .update();
    }

    public void insertExplanation(long warningId, long accountId, String text, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO warning_explanations (warning_id, submitted_by, explanation, submitted_at)
                VALUES (:warningId, :accountId, :text, :at)
                """)
                .param("warningId", warningId)
                .param("accountId", accountId)
                .param("text", text)
                .param("at", at)
                .update();
    }

    public Optional<WarningView> findView(long id) {
        return jdbc.sql(VIEW_SELECT + " WHERE w.id = :id").param("id", id).query(this::mapView).optional();
    }

    public List<WarningView> listForAccount(long accountId) {
        return jdbc.sql(VIEW_SELECT + " WHERE w.account_id = :accountId ORDER BY w.created_at DESC, w.id DESC")
                .param("accountId", accountId)
                .query(this::mapView)
                .list();
    }

    public List<WarningView> listByStatuses(List<String> statuses) {
        return jdbc.sql(VIEW_SELECT + " WHERE w.status IN (:statuses) ORDER BY w.created_at, w.id")
                .param("statuses", statuses)
                .query(this::mapView)
                .list();
    }

    /** Keep completed decisions visible after they leave the queue, including the final decision on an appeal. */
    public List<WarningView> recentDecisions() {
        return jdbc.sql(VIEW_SELECT + """
                 WHERE w.status IN ('CONFIRMED', 'DISMISSED') AND w.decided_at IS NOT NULL
                 ORDER BY COALESCE(w.appeal_decided_at, w.decided_at) DESC, w.id DESC LIMIT 5
                """).query(this::mapView).list();
    }

    /** Warnings and appeals an administrator still has to decide, as listed under Admin → Warnings and appeals. */
    public static final List<String> TO_DECIDE = List.of("PENDING", "EXPLAINED", "APPEALED");

    public int countByStatuses(List<String> statuses) {
        return jdbc.sql("SELECT COUNT(*) FROM warnings WHERE status IN (:statuses)")
                .param("statuses", statuses)
                .query(Integer.class)
                .single();
    }

    public int countConfirmed(long accountId) {
        return jdbc.sql("SELECT COUNT(*) FROM warnings WHERE account_id = :accountId AND " + COUNTS)
                .param("accountId", accountId)
                .query(Integer.class)
                .single();
    }

    /** When at least {@code count} warnings count against the account: when the latest of them was confirmed. */
    public Optional<OffsetDateTime> latestConfirmationOnceAtLeast(long accountId, int count) {
        return jdbc.sql("SELECT MAX(decided_at) FROM warnings WHERE account_id = :accountId AND " + COUNTS
                + " HAVING COUNT(*) >= :count")
                .param("accountId", accountId)
                .param("count", count)
                .query((rs, row) -> rs.getObject(1, OffsetDateTime.class))
                .optional();
    }

    private Warning map(ResultSet rs, int row) throws SQLException {
        long sessionId = rs.getLong("session_id");
        boolean noSession = rs.wasNull();
        long reportId = rs.getLong("report_id");
        boolean noReport = rs.wasNull();
        return new Warning(
                rs.getLong("id"),
                noSession ? null : sessionId,
                noReport ? null : reportId,
                rs.getLong("account_id"),
                rs.getString("warning_type"),
                rs.getString("status"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("decided_at", OffsetDateTime.class),
                rs.getObject("appealed_at", OffsetDateTime.class));
    }

    private WarningView mapView(ResultSet rs, int row) throws SQLException {
        int court = rs.getInt("court_number");
        boolean noCourt = rs.wasNull();
        java.time.LocalTime start = rs.getObject("start_time", java.time.LocalTime.class);
        return new WarningView(
                rs.getLong("id"),
                rs.getString("warning_type"),
                rs.getString("status"),
                rs.getObject("schedule_date", LocalDate.class),
                noCourt ? null : court,
                start == null ? null : start.toString(),
                rs.getString("full_name"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("decided_at", OffsetDateTime.class),
                rs.getString("latest_explanation"),
                rs.getObject("appealed_at", OffsetDateTime.class),
                rs.getString("comment"),
                rs.getString("permit_number"),
                rs.getString("venue_name"),
                rs.getString("venue_slug"),
                rs.getObject("session_id", Long.class),
                rs.getObject("evidence_report_id", Long.class),
                rs.getString("evidence_status"),
                rs.getBoolean("accepted_check_in"),
                rs.getObject("last_decision_at", OffsetDateTime.class),
                rs.getString("decided_by_name"));
    }

    /** Open warnings of a revoked session no longer apply. Returns how many were dismissed. */
    public int dismissOpenForSession(long sessionId, long adminId, OffsetDateTime at) {
        return jdbc.sql("""
                UPDATE warnings SET status = 'DISMISSED', decided_at = :at, decided_by = :adminId
                WHERE session_id = :sessionId AND status IN ('PENDING', 'EXPLAINED')
                """)
                .param("sessionId", sessionId)
                .param("adminId", adminId)
                .param("at", at)
                .update();
    }
}
