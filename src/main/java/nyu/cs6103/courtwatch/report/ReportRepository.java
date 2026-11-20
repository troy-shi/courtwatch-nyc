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

import nyu.cs6103.courtwatch.ocr.OcrResultRepository;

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

    /** An issued on-site code; reportId is set once a report has used it. */
    public record SiteCode(long id, long accountId, long scheduleId, int court, LocalTime startTime, String code,
            OffsetDateTime expiresAt, Long reportId) {
    }

    public long insertSiteCode(long accountId, long scheduleId, int court, LocalTime startTime, String code,
            double latitude, double longitude, OffsetDateTime issuedAt, OffsetDateTime expiresAt) {
        return jdbc.sql("""
                INSERT INTO site_codes (account_id, schedule_id, court_number, start_time, code, latitude, longitude,
                                        issued_at, expires_at)
                VALUES (:accountId, :scheduleId, :court, :startTime, :code, :latitude, :longitude, :issuedAt, :expiresAt)
                RETURNING id
                """)
                .param("accountId", accountId)
                .param("scheduleId", scheduleId)
                .param("court", court)
                .param("startTime", startTime)
                .param("code", code)
                .param("latitude", latitude)
                .param("longitude", longitude)
                .param("issuedAt", issuedAt)
                .param("expiresAt", expiresAt)
                .query(Long.class)
                .single();
    }

    public int countSiteCodesSince(long accountId, OffsetDateTime since) {
        return jdbc.sql("SELECT COUNT(*) FROM site_codes WHERE account_id = :accountId AND issued_at > :since")
                .param("accountId", accountId)
                .param("since", since)
                .query(Integer.class)
                .single();
    }

    /** Row lock so two reports sent at once cannot both use the same code. */
    public Optional<SiteCode> lockSiteCode(long id) {
        return jdbc.sql("""
                SELECT id, account_id, schedule_id, court_number, start_time, code, expires_at, report_id
                FROM site_codes WHERE id = :id FOR UPDATE
                """)
                .param("id", id)
                .query((rs, row) -> new SiteCode(rs.getLong("id"), rs.getLong("account_id"), rs.getLong("schedule_id"),
                        rs.getInt("court_number"), rs.getObject("start_time", LocalTime.class), rs.getString("code"),
                        rs.getObject("expires_at", OffsetDateTime.class), (Long) rs.getObject("report_id")))
                .optional();
    }

    public void useSiteCode(long id, long reportId) {
        jdbc.sql("UPDATE site_codes SET report_id = :reportId WHERE id = :id AND report_id IS NULL")
                .param("id", id)
                .param("reportId", reportId)
                .update();
    }

    public Optional<String> siteCodeForReport(long reportId) {
        return jdbc.sql("SELECT code FROM site_codes WHERE report_id = :reportId")
                .param("reportId", reportId)
                .query(String.class)
                .optional();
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
            int durationHours, String playType, String status, String reason, String source, OffsetDateTime receivedAt) {
    }

    public List<ReportSummary> listByReporter(long reporterId) {
        return jdbc.sql("""
                SELECT r.id, v.slug AS venue_slug, v.name AS venue_name, p.schedule_date, r.court_number,
                       r.start_time, r.duration_hours, r.play_type, r.status, r.rejection_reason, r.source, r.received_at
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

    public record ReviewRow(ReportSummary summary, String reporterName, String reporterPermit, BigDecimal distanceMeters,
            boolean locationValid, boolean evidenceReady, OcrResultRepository.StoredReading ocr, String siteCode) {
    }

    /** Everything the review page shows except the players, in one query instead of several per report. */
    public List<ReviewRow> reviewQueue(Report.Status status) {
        return jdbc.sql("""
                SELECT r.id, v.slug AS venue_slug, v.name AS venue_name, p.schedule_date, r.court_number,
                       r.start_time, r.duration_hours, r.play_type, r.status, r.rejection_reason, r.source,
                       r.received_at, r.distance_meters, r.location_valid,
                       a.full_name AS reporter_name, a.permit_number AS reporter_permit,
                       EXISTS (SELECT 1 FROM evidence_files e WHERE e.report_id = r.id AND e.processing_status = 'READY')
                           AS evidence_ready,
                       o.report_id AS ocr_report, o.extracted_name, o.extracted_permit, o.extracted_court,
                       o.extracted_time, o.confidence, o.raw_diagnostic, o.extracted_code, sc.code AS site_code
                FROM reports r
                JOIN published_schedules p ON p.id = r.schedule_id
                JOIN venues v ON v.id = p.venue_id
                JOIN accounts a ON a.id = r.reporter_id
                LEFT JOIN ocr_results o ON o.report_id = r.id
                LEFT JOIN site_codes sc ON sc.report_id = r.id
                WHERE r.status = :status
                ORDER BY r.received_at, r.id
                LIMIT 200
                """)
                .param("status", status.name())
                .query((rs, row) -> new ReviewRow(mapSummary(rs, row), rs.getString("reporter_name"),
                        rs.getString("reporter_permit"), rs.getBigDecimal("distance_meters"),
                        rs.getBoolean("location_valid"), rs.getBoolean("evidence_ready"),
                        rs.getObject("ocr_report") == null ? null : OcrResultRepository.mapReading(rs),
                        rs.getString("site_code")))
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
