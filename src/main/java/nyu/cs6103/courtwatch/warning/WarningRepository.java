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
            OffsetDateTime appealedAt) {
    }

    /** Statuses that count against a player: confirmed, and confirmed but under appeal. */
    private static final String COUNTS = "status IN ('CONFIRMED', 'APPEALED')";

    private static final String VIEW_SELECT = """
            SELECT w.id, w.warning_type, w.status, w.created_at, w.decided_at, w.appealed_at, a.full_name,
                   COALESCE(sp.schedule_date, rp.schedule_date) AS schedule_date,
                   COALESCE(cs.court_number, r.court_number) AS court_number,
                   COALESCE(cs.start_time, r.start_time) AS start_time,
                   (SELECT e.explanation FROM warning_explanations e WHERE e.warning_id = w.id
                    ORDER BY e.submitted_at DESC, e.id DESC LIMIT 1) AS latest_explanation
            FROM warnings w
            JOIN accounts a ON a.id = w.account_id
            LEFT JOIN confirmed_sessions cs ON cs.id = w.session_id
            LEFT JOIN published_schedules sp ON sp.id = cs.schedule_id
            LEFT JOIN reports r ON r.id = w.report_id
            LEFT JOIN published_schedules rp ON rp.id = r.schedule_id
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

    public boolean insertReportWarning(long reportId, long accountId, String type, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO warnings (report_id, account_id, warning_type, created_at)
                VALUES (:reportId, :accountId, :type, :at)
                ON CONFLICT (report_id, account_id, warning_type) WHERE report_id IS NOT NULL DO NOTHING
                """)
                .param("reportId", reportId)
                .param("accountId", accountId)
                .param("type", type)
                .param("at", at)
                .update() == 1;
    }

    /** A warning an administrator gives directly, already decided by them; the player can still appeal it once. */
    public void insertConfirmedReportWarning(long reportId, long accountId, long adminId, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO warnings (report_id, account_id, warning_type, status, created_at, decided_at, decided_by)
                VALUES (:reportId, :accountId, 'SUSPECTED_FALSE_REPORT', 'CONFIRMED', :at, :at, :adminId)
                ON CONFLICT (report_id, account_id, warning_type) WHERE report_id IS NOT NULL
                DO UPDATE SET status = 'CONFIRMED', decided_at = :at, decided_by = :adminId
                """)
                .param("reportId", reportId)
                .param("accountId", accountId)
                .param("adminId", adminId)
                .param("at", at)
                .update();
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
                rs.getObject("appealed_at", OffsetDateTime.class));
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
