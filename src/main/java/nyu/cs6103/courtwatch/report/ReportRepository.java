package nyu.cs6103.courtwatch.report;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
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
            Double latitude, Double longitude, boolean locationValid, Double distanceMeters, Report.Status status,
            String rejectionReason, Report.Source source, OffsetDateTime receivedAt) {
    }

    /** Reports are append-only evidence: they are inserted, then only their status moves. */
    public long insert(NewReport report) {
        return jdbc.sql("""
                INSERT INTO reports (schedule_id, reporter_id, court_number, start_time, duration_hours, play_type,
                                     latitude, longitude, location_valid, distance_meters, status, rejection_reason,
                                     source, received_at, status_changed_at)
                VALUES (:scheduleId, :reporterId, :court, :startTime, :duration, :playType,
                        :latitude, :longitude, :locationValid, :distance, :status, :reason,
                        :source, :receivedAt, :receivedAt)
                RETURNING id
                """)
                .param("scheduleId", report.scheduleId())
                .param("reporterId", report.reporterId())
                .param("court", report.court())
                .param("startTime", report.startTime())
                .param("duration", report.playType().durationHours())
                .param("playType", report.playType().name())
                .param("latitude", report.latitude())
                .param("longitude", report.longitude())
                .param("locationValid", report.locationValid())
                .param("distance", report.distanceMeters())
                .param("status", report.status().name())
                .param("reason", report.rejectionReason())
                .param("source", report.source().name())
                .param("receivedAt", report.receivedAt())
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

    public void deleteParticipants(long reportId) {
        jdbc.sql("DELETE FROM report_participants WHERE report_id = :reportId").param("reportId", reportId).update();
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
                WHERE report_id = :reportId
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

    public record ReportSummary(long id, LocalDate date, int court, String startTime, String playType, String status,
            String reason, String source, OffsetDateTime receivedAt) {
    }

    public List<ReportSummary> listByReporter(long reporterId) {
        return jdbc.sql("""
                SELECT r.id, p.schedule_date, r.court_number, r.start_time, r.play_type, r.status,
                       r.rejection_reason, r.source, r.received_at
                FROM reports r JOIN published_schedules p ON p.id = r.schedule_id
                WHERE r.reporter_id = :reporterId
                ORDER BY r.received_at DESC, r.id DESC
                LIMIT 50
                """)
                .param("reporterId", reporterId)
                .query(this::mapSummary)
                .list();
    }

    public List<ReportSummary> listByStatus(Report.Status status) {
        return jdbc.sql("""
                SELECT r.id, p.schedule_date, r.court_number, r.start_time, r.play_type, r.status,
                       r.rejection_reason, r.source, r.received_at
                FROM reports r JOIN published_schedules p ON p.id = r.schedule_id
                WHERE r.status = :status
                ORDER BY r.received_at, r.id
                LIMIT 200
                """)
                .param("status", status.name())
                .query(this::mapSummary)
                .list();
    }

    public int countByStatus(long scheduleId, Report.Status status) {
        return jdbc.sql("SELECT COUNT(*) FROM reports WHERE schedule_id = :scheduleId AND status = :status")
                .param("scheduleId", scheduleId)
                .param("status", status.name())
                .query(Integer.class)
                .single();
    }

    private ReportSummary mapSummary(ResultSet rs, int row) throws SQLException {
        return new ReportSummary(
                rs.getLong("id"),
                rs.getObject("schedule_date", LocalDate.class),
                rs.getInt("court_number"),
                rs.getObject("start_time", LocalTime.class).toString(),
                rs.getString("play_type"),
                rs.getString("status"),
                rs.getString("rejection_reason"),
                rs.getString("source"),
                rs.getObject("received_at", OffsetDateTime.class));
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
