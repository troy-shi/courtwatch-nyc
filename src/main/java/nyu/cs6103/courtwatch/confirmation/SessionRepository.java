package nyu.cs6103.courtwatch.confirmation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads and ends confirmed sessions. Ending a session keeps the row and its history. */
@Repository
public class SessionRepository {

    public enum Status { ACTIVE, CANCELLED, REVOKED }

    public record Session(long id, long scheduleId, LocalDate date, int court, LocalTime startTime, int durationHours,
            String playType, Status status, long sourceReportId, long reporterId, String source, String endReason,
            OffsetDateTime endedAt, boolean attendanceTracked, String venueName) {
    }

    /** displayName and avatarName are the public profile; null for players without an account or profile. */
    public record Participant(String fullName, String permitNumber, boolean hasAccount, boolean checkedIn,
            String displayName, String avatarName) {
    }

    public record AdminView(long id, String venueName, LocalDate date, int court, String startTime, int durationHours, String playType,
            String status, long reportId, String source, String endReason, OffsetDateTime endedAt,
            List<Participant> participants) {
    }

    private static final String SELECT = """
            SELECT cs.id, cs.schedule_id, ps.schedule_date, cs.court_number, cs.start_time, cs.duration_hours,
                   cs.play_type, cs.status, cs.source_report_id, r.reporter_id, r.source, cs.end_reason, cs.ended_at,
                   cs.attendance_tracked, v.name AS venue_name
            FROM confirmed_sessions cs
            JOIN published_schedules ps ON ps.id = cs.schedule_id
            JOIN venues v ON v.id = ps.venue_id
            JOIN reports r ON r.id = cs.source_report_id
            """;

    private final JdbcClient jdbc;

    public SessionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Session> findById(long id) {
        return jdbc.sql(SELECT + " WHERE cs.id = :id").param("id", id).query(this::map).optional();
    }

    /** The active session holding this court hour of one sheet, if any (only active sessions own slot rows). */
    public Optional<Session> findActiveAt(long scheduleId, int court, LocalTime slot) {
        return jdbc.sql(SELECT + """
                JOIN confirmed_slots s ON s.session_id = cs.id
                WHERE s.schedule_id = :scheduleId AND s.court_number = :court AND s.slot_time = :slot
                """)
                .param("scheduleId", scheduleId)
                .param("court", court)
                .param("slot", slot)
                .query(this::map)
                .optional();
    }

    /**
     * Locks the session row. Callers lock the source report first, the same order confirmation
     * uses, so a cancellation and a confirmation never deadlock.
     */
    public Optional<Session> lockBySourceReport(long reportId) {
        return jdbc.sql(SELECT + " WHERE cs.source_report_id = :reportId FOR UPDATE OF cs")
                .param("reportId", reportId)
                .query(this::map)
                .optional();
    }

    /**
     * Moves an active session to another court hour of the same sheet: it lets go of its hours and takes the new ones.
     * Throws DuplicateKeyException when another session holds one of them, and then the caller's transaction undoes both.
     */
    public void move(Session session, int court, LocalTime start) {
        jdbc.sql("UPDATE confirmed_sessions SET court_number = :court, start_time = :start WHERE id = :id")
                .param("id", session.id())
                .param("court", court)
                .param("start", start)
                .update();
        jdbc.sql("DELETE FROM confirmed_slots WHERE session_id = :id").param("id", session.id()).update();
        jdbc.sql("""
                INSERT INTO confirmed_slots (session_id, schedule_id, court_number, slot_time)
                SELECT :id, :scheduleId, :court, CAST(:start AS TIME) + make_interval(hours => h.n)
                FROM generate_series(0, :hours - 1) AS h(n) ORDER BY h.n
                """)
                .param("id", session.id())
                .param("scheduleId", session.scheduleId())
                .param("court", court)
                .param("start", start)
                .param("hours", session.durationHours())
                .update();
    }

    /** Marks the session ended, frees its court hours, and releases its players for the day. */
    public void end(long sessionId, Status status, Long actorId, String reason, OffsetDateTime at) {
        jdbc.sql("""
                UPDATE confirmed_sessions
                SET status = :status, ended_at = :at, ended_by = :actorId, end_reason = :reason
                WHERE id = :id AND status = 'ACTIVE'
                """)
                .param("id", sessionId)
                .param("status", status.name())
                .param("at", at)
                .param("actorId", actorId)
                .param("reason", reason)
                .update();
        jdbc.sql("DELETE FROM confirmed_slots WHERE session_id = :id").param("id", sessionId).update();
        jdbc.sql("UPDATE session_participants SET released_at = :at WHERE session_id = :id AND released_at IS NULL")
                .param("id", sessionId)
                .param("at", at)
                .update();
    }

    public List<AdminView> listForDate(LocalDate date) {
        return listForDate(date, null);
    }

    public List<AdminView> listForDate(LocalDate date, Long venueId) {
        var query = jdbc.sql(SELECT + " WHERE ps.schedule_date = :date"
                + (venueId == null ? "" : " AND ps.venue_id = :venueId")
                + " ORDER BY v.name, cs.court_number, cs.start_time, cs.id").param("date", date);
        if (venueId != null) query = query.param("venueId", venueId);
        List<Session> sessions = query.query(this::map).list();
        // One query for every session's players instead of one per session.
        Map<Long, List<Participant>> players = new HashMap<>();
        if (!sessions.isEmpty()) {
            jdbc.sql(PARTICIPANTS + " WHERE sp.session_id IN (:ids) ORDER BY sp.session_id, sp.position_number")
                    .param("ids", sessions.stream().map(Session::id).toList())
                    .query((rs, row) -> {
                        players.computeIfAbsent(rs.getLong("session_id"), id -> new ArrayList<>()).add(participant(rs));
                        return null;
                    })
                    .list();
        }
        return sessions.stream().map(session -> new AdminView(session.id(), session.venueName(), session.date(), session.court(),
                session.startTime().toString(), session.durationHours(), session.playType(), session.status().name(),
                session.sourceReportId(), session.source(), session.endReason(), session.endedAt(),
                players.getOrDefault(session.id(), List.of()))).toList();
    }

    /** Emails of the listed players who have an active account; they get notified about changes. */
    public List<String> recipientEmails(long sessionId) {
        return jdbc.sql("""
                SELECT a.email FROM session_participants sp JOIN accounts a ON a.id = sp.account_id
                WHERE sp.session_id = :id AND a.status = 'ACTIVE'
                ORDER BY sp.position_number
                """)
                .param("id", sessionId)
                .query(String.class)
                .list();
    }

    private static final String PARTICIPANTS = """
            SELECT sp.session_id, sp.display_label, sp.permit_number, sp.account_id IS NOT NULL AS has_account,
                   EXISTS (SELECT 1 FROM check_ins c
                           WHERE c.session_id = sp.session_id AND c.account_id = sp.account_id AND c.accepted)
                       AS checked_in,
                   a.display_name, a.avatar_name
            FROM session_participants sp
            LEFT JOIN accounts a ON a.id = sp.account_id
            """;

    public List<Participant> participants(long sessionId) {
        return jdbc.sql(PARTICIPANTS + " WHERE sp.session_id = :id ORDER BY sp.position_number")
                .param("id", sessionId)
                .query((rs, row) -> participant(rs))
                .list();
    }

    private static Participant participant(ResultSet rs) throws SQLException {
        return new Participant(rs.getString("display_label"), rs.getString("permit_number"),
                rs.getBoolean("has_account"), rs.getBoolean("checked_in"), rs.getString("display_name"),
                rs.getString("avatar_name"));
    }

    private Session map(ResultSet rs, int row) throws SQLException {
        return new Session(
                rs.getLong("id"),
                rs.getLong("schedule_id"),
                rs.getObject("schedule_date", LocalDate.class),
                rs.getInt("court_number"),
                rs.getObject("start_time", LocalTime.class),
                rs.getInt("duration_hours"),
                rs.getString("play_type"),
                Status.valueOf(rs.getString("status")),
                rs.getLong("source_report_id"),
                rs.getLong("reporter_id"),
                rs.getString("source"),
                rs.getString("end_reason"),
                rs.getObject("ended_at", OffsetDateTime.class),
                rs.getBoolean("attendance_tracked"),
                rs.getString("venue_name"));
    }
}
