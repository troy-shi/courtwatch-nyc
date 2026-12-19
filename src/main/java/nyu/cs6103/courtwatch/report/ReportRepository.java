package nyu.cs6103.courtwatch.report;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;


@Repository
public class ReportRepository {

    private static final String COLUMNS = """
            id, schedule_id, reporter_id, court_number, start_time, duration_hours, play_type,
            location_valid, distance_meters, status, rejection_reason, source, received_at
            """;

    private final JdbcClient jdbc;

    public ReportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record NewReport(long scheduleId, long reporterId, int court, LocalTime startTime, Report.PlayType playType,
            int durationHours, Double latitude, Double longitude, boolean locationValid, Double distanceMeters, Report.Status status,
            String rejectionReason, Report.Source source, OffsetDateTime receivedAt, String note) {

        public NewReport(long scheduleId, long reporterId, int court, LocalTime startTime, Report.PlayType playType,
                int durationHours, Double latitude, Double longitude, boolean locationValid, Double distanceMeters,
                Report.Status status, String rejectionReason, Report.Source source, OffsetDateTime receivedAt) {
            this(scheduleId, reporterId, court, startTime, playType, durationHours, latitude, longitude, locationValid,
                    distanceMeters, status, rejectionReason, source, receivedAt, null);
        }
    }

    /** Reports are append-only evidence: they are inserted, then only their status moves. */
    public long insert(NewReport report) {
        return jdbc.sql("""
                INSERT INTO reports (schedule_id, reporter_id, court_number, start_time, duration_hours, play_type,
                                     latitude, longitude, location_valid, distance_meters, status, rejection_reason,
                                     source, received_at, status_changed_at, note)
                VALUES (:scheduleId, :reporterId, :court, :startTime, :duration, :playType,
                        :latitude, :longitude, :locationValid, :distance, :status, :reason,
                        :source, :receivedAt, :receivedAt, :note)
                RETURNING id
                """)
                .param("scheduleId", report.scheduleId())
                .param("reporterId", report.reporterId())
                .param("court", report.court())
                .param("startTime", report.startTime())
                .param("duration", report.durationHours())
                .param("playType", report.playType().name())
                .param("latitude", report.latitude())
                .param("longitude", report.longitude())
                .param("locationValid", report.locationValid())
                .param("distance", report.distanceMeters())
                .param("status", report.status().name())
                .param("reason", report.rejectionReason())
                .param("source", report.source().name())
                .param("receivedAt", report.receivedAt())
                .param("note", report.note())
                .query(Long.class)
                .single();
    }

    public void insertParticipant(long reportId, Report.Participant participant) {
        jdbc.sql("""
                INSERT INTO report_participants (report_id, position_number, full_name, permit_number)
                VALUES (:reportId, :position, :fullName, :permit)
                """)
                .param("reportId", reportId)
                .param("position", participant.position())
                .param("fullName", participant.fullName())
                .param("permit", participant.permitNumber())
                .update();
    }

    /** Reports are append-only evidence: an earlier list of players is kept, only marked as replaced. */
    public void supersedeParticipants(long reportId, OffsetDateTime at) {
        jdbc.sql("UPDATE report_participants SET superseded_at = :at WHERE report_id = :reportId AND superseded_at IS NULL")
                .param("reportId", reportId)
                .param("at", at)
                .update();
    }

    public Optional<Report> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM reports WHERE id = :id")
                .param("id", id)
                .query(this::map)
                .optional();
    }

    /** Row lock so a worker and an administrator cannot decide the same report at once. */
    public Optional<Report> lockById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM reports WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(this::map)
                .optional();
    }

    public List<Report.Participant> participants(long reportId) {
        return jdbc.sql("""
                SELECT position_number, full_name, permit_number
                FROM report_participants
                WHERE report_id = :reportId AND superseded_at IS NULL
                ORDER BY position_number
                """)
                .param("reportId", reportId)
                .query((rs, row) -> new Report.Participant(
                        rs.getInt("position_number"), rs.getString("full_name"), rs.getString("permit_number")))
                .list();
    }

    public void updateStatus(long id, Report.Status status, String reason, OffsetDateTime at) {
        jdbc.sql("""
                UPDATE reports SET status = :status, rejection_reason = :reason, status_changed_at = :at
                WHERE id = :id
                """)
                .param("id", id)
                .param("status", status.name())
                .param("reason", reason)
                .param("at", at)
                .update();
    }

    public void markReviewed(long id, long adminId, OffsetDateTime at) {
        jdbc.sql("UPDATE reports SET reviewed_by = :adminId, reviewed_at = :at WHERE id = :id")
                .param("id", id)
                .param("adminId", adminId)
                .param("at", at)
                .update();
    }

    public record ReportSummary(long id, String venue, String venueName, LocalDate date, int court, String startTime,
            int durationHours, String playType, String status, String reason, String source, OffsetDateTime receivedAt, String note) {
    }

    public List<ReportSummary> listByReporter(long reporterId) {
        return jdbc.sql("""
                SELECT r.id, v.slug AS venue_slug, v.name AS venue_name, p.schedule_date, r.court_number,
                       r.start_time, r.duration_hours, r.play_type, r.status, r.rejection_reason, r.source, r.received_at, r.note
                FROM reports r JOIN published_schedules p ON p.id = r.schedule_id JOIN venues v ON v.id = p.venue_id
                WHERE r.reporter_id = :reporterId
                ORDER BY r.received_at DESC, r.id DESC
                LIMIT 50
                """)
                .param("reporterId", reporterId)
                .query(this::mapSummary)
                .list();
    }

    /** Current players (key true) and replaced earlier lists (key false) for many reports in one query. */
    public Map<Long, Map<Boolean, List<Report.Participant>>> participantsFor(Collection<Long> reportIds) {
        Map<Long, Map<Boolean, List<Report.Participant>>> result = new HashMap<>();
        if (reportIds.isEmpty()) {
            return result;
        }
        jdbc.sql("""
                SELECT report_id, position_number, full_name, permit_number, superseded_at IS NULL AS current
                FROM report_participants WHERE report_id IN (:ids)
                ORDER BY report_id, superseded_at NULLS FIRST, position_number
                """)
                .param("ids", reportIds)
                .query((rs, row) -> result.computeIfAbsent(rs.getLong("report_id"), id -> new HashMap<>())
                        .computeIfAbsent(rs.getBoolean("current"), current -> new ArrayList<>())
                        .add(new Report.Participant(rs.getInt("position_number"), rs.getString("full_name"),
                                rs.getString("permit_number"))))
                .list();
        return result;
    }

    /** A player of a report who already holds another active session on the same sheet: the one-session-per-day clash. */
    public record SameDayBooking(String permitNumber, String fullName, int court, LocalTime startTime) {
    }

    /** Active sessions on this sheet that already hold one of these permits (normalized), with the name on that session. */
    public List<SameDayBooking> activeSessionsForPermits(long scheduleId, Collection<String> permits) {
        if (permits.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT sp.permit_number, sp.display_label, cs.court_number, cs.start_time
                FROM session_participants sp JOIN confirmed_sessions cs ON cs.id = sp.session_id
                WHERE sp.schedule_id = :schedule AND sp.permit_number IN (:permits) AND sp.released_at IS NULL
                ORDER BY sp.permit_number
                """)
                .param("schedule", scheduleId)
                .param("permits", permits)
                .query((rs, row) -> new SameDayBooking(rs.getString("permit_number"), rs.getString("display_label"),
                        rs.getInt("court_number"), rs.getObject("start_time", LocalTime.class)))
                .list();
    }

    /** For each report, its current players' other active sessions on the same sheet, so a dispute can name them. */
    public Map<Long, List<SameDayBooking>> sameDayBookingsFor(Collection<Long> reportIds) {
        Map<Long, List<SameDayBooking>> result = new HashMap<>();
        if (reportIds.isEmpty()) {
            return result;
        }
        jdbc.sql("""
                SELECT r.id AS report_id, rp.permit_number, rp.full_name, cs.court_number, cs.start_time
                FROM reports r
                JOIN report_participants rp ON rp.report_id = r.id AND rp.superseded_at IS NULL
                JOIN session_participants sp ON sp.schedule_id = r.schedule_id
                     AND sp.permit_number = rp.permit_number AND sp.released_at IS NULL
                JOIN confirmed_sessions cs ON cs.id = sp.session_id
                WHERE r.id IN (:ids) AND cs.source_report_id IS DISTINCT FROM r.id
                ORDER BY r.id, rp.position_number
                """)
                .param("ids", reportIds)
                .query((rs, row) -> result.computeIfAbsent(rs.getLong("report_id"), id -> new ArrayList<>())
                        .add(new SameDayBooking(rs.getString("permit_number"), rs.getString("full_name"),
                                rs.getInt("court_number"), rs.getObject("start_time", LocalTime.class))))
                .list();
        return result;
    }

    public record Waiting(int sheetChecks, int reviews, int disputes) {
    }

    /** What waits for an administrator, counted in one query: sheet checks, other reports to review, disputed reports. */
    public Waiting countWaiting() {
        return jdbc.sql("""
                SELECT COUNT(*) FILTER (WHERE status = 'PENDING_REVIEW' AND source = 'SHEET_CHECK') AS checks,
                       COUNT(*) FILTER (WHERE status = 'PENDING_REVIEW' AND source <> 'SHEET_CHECK') AS reviews,
                       COUNT(*) FILTER (WHERE status = 'CONFLICT') AS disputes
                FROM reports WHERE status IN ('PENDING_REVIEW', 'CONFLICT')
                """)
                .query((rs, row) -> new Waiting(rs.getInt("checks"), rs.getInt("reviews"), rs.getInt("disputes")))
                .single();
    }

    /** The booking the app shows for a report's court hour; byPlayer is false when an administrator entered it. */
    public record Booking(long sessionId, long reporterId, String reporterName, String reporterPermit, boolean byPlayer) {
    }

    public record ReviewRow(ReportSummary summary, long reporterId, String reporterName, String reporterPermit, BigDecimal distanceMeters,
            boolean locationValid, boolean evidenceReady, Booking booking) {
    }

    /** Everything the review page shows except the players, in one query instead of several per report. */
    public List<ReviewRow> reviewQueue(Report.Status status) {
        return jdbc.sql("""
                SELECT r.id, v.slug AS venue_slug, v.name AS venue_name, p.schedule_date, r.court_number,
                       r.start_time, r.duration_hours, r.play_type, r.status, r.rejection_reason, r.source,
                       r.received_at, r.note, r.distance_meters, r.location_valid,
                       a.id AS reporter_id, a.full_name AS reporter_name, a.permit_number AS reporter_permit,
                       EXISTS (SELECT 1 FROM evidence_files e WHERE e.report_id = r.id AND e.processing_status = 'READY')
                           AS evidence_ready,
                       s.id AS booking_id, b.source AS booking_source,
                       ba.id AS booking_reporter, ba.full_name AS booking_name, ba.permit_number AS booking_permit
                FROM reports r
                JOIN published_schedules p ON p.id = r.schedule_id
                JOIN venues v ON v.id = p.venue_id
                JOIN accounts a ON a.id = r.reporter_id
                LEFT JOIN confirmed_slots cs ON cs.schedule_id = r.schedule_id AND cs.court_number = r.court_number
                    AND cs.slot_time = r.start_time
                LEFT JOIN confirmed_sessions s ON s.id = cs.session_id
                LEFT JOIN reports b ON b.id = s.source_report_id
                LEFT JOIN accounts ba ON ba.id = b.reporter_id
                WHERE r.status = :status
                ORDER BY r.received_at, r.id
                LIMIT 200
                """)
                .param("status", status.name())
                .query((rs, row) -> new ReviewRow(mapSummary(rs, row), rs.getLong("reporter_id"), rs.getString("reporter_name"),
                        rs.getString("reporter_permit"), rs.getBigDecimal("distance_meters"),
                        rs.getBoolean("location_valid"), rs.getBoolean("evidence_ready"), mapBooking(rs)))
                .list();
    }

    private static Booking mapBooking(ResultSet rs) throws SQLException {
        long sessionId = rs.getLong("booking_id");
        return rs.wasNull() ? null : new Booking(sessionId, rs.getLong("booking_reporter"), rs.getString("booking_name"), rs.getString("booking_permit"),
                Report.Source.PLAYER.name().equals(rs.getString("booking_source")));
    }

    private ReportSummary mapSummary(ResultSet rs, int row) throws SQLException {
        return new ReportSummary(
                rs.getLong("id"),
                rs.getString("venue_slug"),
                rs.getString("venue_name"),
                rs.getObject("schedule_date", LocalDate.class),
                rs.getInt("court_number"),
                rs.getObject("start_time", LocalTime.class).toString(),
                rs.getInt("duration_hours"),
                rs.getString("play_type"),
                rs.getString("status"),
                rs.getString("rejection_reason"),
                rs.getString("source"),
                rs.getObject("received_at", OffsetDateTime.class),
                rs.getString("note"));
    }

    private Report map(ResultSet rs, int row) throws SQLException {
        BigDecimal distance = rs.getBigDecimal("distance_meters");
        return new Report(
                rs.getLong("id"),
                rs.getLong("schedule_id"),
                rs.getLong("reporter_id"),
                rs.getInt("court_number"),
                rs.getObject("start_time", LocalTime.class),
                rs.getInt("duration_hours"),
                Report.PlayType.valueOf(rs.getString("play_type")),
                rs.getBoolean("location_valid"),
                distance,
                Report.Status.valueOf(rs.getString("status")),
                rs.getString("rejection_reason"),
                Report.Source.valueOf(rs.getString("source")),
                rs.getObject("received_at", OffsetDateTime.class));
    }
}
