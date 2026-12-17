package nyu.cs6103.courtwatch.attendance;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AttendanceRepository {

    public record SessionInfo(long id, long venueId, LocalDate date, LocalTime startTime, int durationHours,
            boolean attendanceTracked, OffsetDateTime evaluatedAt, boolean active) {
    }

    public record EvaluationLock(OffsetDateTime evaluatedAt, boolean active) {
    }

    /**
     * sheetMismatch: an administrator found that the booking is not the line on the paper sheet (a warning that counts).
     * movedFrom: where the player reported it, when an administrator has moved it since.
     */
    public record MySession(long sessionId, String venue, String venueName, LocalDate date, int court, String startTime, int durationHours,
            String playType, boolean attendanceTracked, boolean checkedIn, boolean sheetMismatch, String movedFrom) {
    }

    private final JdbcClient jdbc;

    public AttendanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SessionInfo> findSession(long sessionId) {
        return jdbc.sql("""
                SELECT cs.id, ps.venue_id, ps.schedule_date, cs.start_time, cs.duration_hours, cs.attendance_tracked,
                       cs.attendance_evaluated_at, cs.status
                FROM confirmed_sessions cs JOIN published_schedules ps ON ps.id = cs.schedule_id
                WHERE cs.id = :id
                """)
                .param("id", sessionId)
                .query((rs, row) -> new SessionInfo(
                        rs.getLong("id"),
                        rs.getLong("venue_id"),
                        rs.getObject("schedule_date", LocalDate.class),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getInt("duration_hours"),
                        rs.getBoolean("attendance_tracked"),
                        rs.getObject("attendance_evaluated_at", OffsetDateTime.class),
                        "ACTIVE".equals(rs.getString("status"))))
                .optional();
    }

    public boolean isParticipant(long sessionId, long accountId) {
        return jdbc.sql("SELECT COUNT(*) FROM session_participants WHERE session_id = :sessionId AND account_id = :accountId")
                .param("sessionId", sessionId)
                .param("accountId", accountId)
                .query(Integer.class)
                .single() > 0;
    }

    public List<MySession> sessionsFor(long accountId, LocalDate date) {
        return jdbc.sql("""
                SELECT cs.id, v.slug AS venue_slug, v.name AS venue_name, ps.schedule_date, cs.court_number, cs.start_time,
                       cs.duration_hours, cs.play_type, cs.attendance_tracked,
                       EXISTS (SELECT 1 FROM check_ins c
                               WHERE c.session_id = cs.id AND c.account_id = :accountId AND c.accepted) AS checked_in,
                       EXISTS (SELECT 1 FROM warnings w WHERE w.session_id = cs.id AND w.warning_type = 'SHEET_MISMATCH'
                               AND w.status IN ('CONFIRMED', 'APPEALED')) AS sheet_mismatch,
                       CASE WHEN (r.court_number, r.start_time) <> (cs.court_number, cs.start_time)
                            THEN 'Court ' || r.court_number || ' at ' || to_char(r.start_time, 'HH24:MI') END AS moved_from
                FROM session_participants sp
                JOIN confirmed_sessions cs ON cs.id = sp.session_id
                JOIN published_schedules ps ON ps.id = cs.schedule_id
                JOIN venues v ON v.id = ps.venue_id
                JOIN reports r ON r.id = cs.source_report_id
                WHERE sp.account_id = :accountId AND ps.schedule_date = :date AND cs.status = 'ACTIVE'
                ORDER BY cs.start_time
                """)
                .param("accountId", accountId)
                .param("date", date)
                .query((rs, row) -> new MySession(
                        rs.getLong("id"),
                        rs.getString("venue_slug"),
                        rs.getString("venue_name"),
                        rs.getObject("schedule_date", LocalDate.class),
                        rs.getInt("court_number"),
                        rs.getObject("start_time", LocalTime.class).toString(),
                        rs.getInt("duration_hours"),
                        rs.getString("play_type"),
                        rs.getBoolean("attendance_tracked"),
                        rs.getBoolean("checked_in"),
                        rs.getBoolean("sheet_mismatch"),
                        rs.getString("moved_from")))
                .list();
    }

    /**
     * Inserts an accepted check-in unless one already exists. The partial unique index decides,
     * so two simultaneous taps still produce exactly one accepted row.
     */
    public Optional<Long> insertAccepted(long sessionId, long accountId, double latitude, double longitude,
            OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO check_ins (session_id, account_id, received_at, latitude, longitude, accepted)
                VALUES (:sessionId, :accountId, :at, :latitude, :longitude, TRUE)
                ON CONFLICT (session_id, account_id) WHERE accepted DO NOTHING
                RETURNING id
                """)
                .param("sessionId", sessionId)
                .param("accountId", accountId)
                .param("at", at)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .query(Long.class)
                .optional();
    }

    public void insertRejected(long sessionId, long accountId, Double latitude, Double longitude, String reason,
            OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO check_ins (session_id, account_id, received_at, latitude, longitude, accepted, reason)
                VALUES (:sessionId, :accountId, :at, :latitude, :longitude, FALSE, :reason)
                """)
                .param("sessionId", sessionId)
                .param("accountId", accountId)
                .param("at", at)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("reason", reason)
                .update();
    }

    public record Upcoming(long sessionId, boolean started) {
    }

    /**
     * Tracked sessions that have not ended and start by {@code soon}: the ones whose players should be
     * reminded to check in. {@code started} tells the ones already under way from those about to start.
     */
    public List<Upcoming> notEndedStartingBy(OffsetDateTime now, OffsetDateTime soon, ZoneId zone) {
        return jdbc.sql("""
                SELECT cs.id, ((ps.schedule_date + cs.start_time) AT TIME ZONE :zone) <= :now AS started
                FROM confirmed_sessions cs JOIN published_schedules ps ON ps.id = cs.schedule_id
                WHERE cs.attendance_tracked AND cs.status = 'ACTIVE'
                  AND ((ps.schedule_date + cs.start_time) AT TIME ZONE :zone) <= :soon
                  AND ((ps.schedule_date + cs.start_time + make_interval(hours => cs.duration_hours))
                       AT TIME ZONE :zone) > :now
                ORDER BY cs.id
                """)
                .param("zone", zone.getId())
                .param("now", now)
                .param("soon", soon)
                .query((rs, row) -> new Upcoming(rs.getLong("id"), rs.getBoolean("started")))
                .list();
    }

    /** Sessions whose end time has passed in the venue's time zone and were not yet evaluated. */
    public List<Long> dueForEvaluation(OffsetDateTime now, ZoneId zone) {
        return jdbc.sql("""
                SELECT cs.id
                FROM confirmed_sessions cs JOIN published_schedules ps ON ps.id = cs.schedule_id
                WHERE cs.attendance_tracked AND cs.attendance_evaluated_at IS NULL AND cs.status = 'ACTIVE'
                  AND ((ps.schedule_date + cs.start_time + make_interval(hours => cs.duration_hours))
                       AT TIME ZONE :zone) <= :now
                ORDER BY cs.id
                """)
                .param("zone", zone.getId())
                .param("now", now)
                .query(Long.class)
                .list();
    }

    /** Locks the session; a cancellation or revocation holds the same lock, so they never interleave. */
    public EvaluationLock lockSessionForEvaluation(long sessionId) {
        return jdbc.sql("""
                SELECT attendance_evaluated_at, status FROM confirmed_sessions WHERE id = :id FOR UPDATE
                """)
                .param("id", sessionId)
                .query((rs, row) -> new EvaluationLock(rs.getObject("attendance_evaluated_at", OffsetDateTime.class),
                        "ACTIVE".equals(rs.getString("status"))))
                .single();
    }

    /** Disabled accounts cannot sign in to check in, so they are not warned. */
    public List<Long> participantsWithoutAcceptedCheckIn(long sessionId) {
        return jdbc.sql("""
                SELECT sp.account_id FROM session_participants sp
                JOIN accounts a ON a.id = sp.account_id AND a.status = 'ACTIVE'
                WHERE sp.session_id = :sessionId
                  AND NOT EXISTS (SELECT 1 FROM check_ins c
                                  WHERE c.session_id = sp.session_id AND c.account_id = sp.account_id AND c.accepted)
                ORDER BY sp.account_id
                """)
                .param("sessionId", sessionId)
                .query(Long.class)
                .list();
    }

    public void markEvaluated(long sessionId, OffsetDateTime at) {
        jdbc.sql("UPDATE confirmed_sessions SET attendance_evaluated_at = :at WHERE id = :id")
                .param("id", sessionId)
                .param("at", at)
                .update();
    }
}
