package nyu.cs6103.courtwatch.schedule;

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
public class ScheduleRepository {

    private final JdbcClient jdbc;

    public ScheduleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns empty when the date was already published; the unique key decides, not a prior read. */
    public Optional<Long> insert(String venueName, LocalDate date, long adminId, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO published_schedules (venue_name, schedule_date, published_by, published_at)
                VALUES (:venue, :date, :adminId, :at)
                ON CONFLICT (venue_name, schedule_date) DO NOTHING
                RETURNING id
                """)
                .param("venue", venueName)
                .param("date", date)
                .param("adminId", adminId)
                .param("at", at)
                .query(Long.class)
                .optional();
    }

    public Optional<Schedule> findByDate(String venueName, LocalDate date) {
        return jdbc.sql("""
                SELECT id, venue_name, schedule_date, published_by, published_at
                FROM published_schedules
                WHERE venue_name = :venue AND schedule_date = :date
                """)
                .param("venue", venueName)
                .param("date", date)
                .query(this::map)
                .optional();
    }

    public Optional<Schedule> findById(long id) {
        return jdbc.sql("""
                SELECT id, venue_name, schedule_date, published_by, published_at
                FROM published_schedules
                WHERE id = :id
                """)
                .param("id", id)
                .query(this::map)
                .optional();
    }

    public record ConfirmedSlotRow(int court, LocalTime slotTime, String playType, OffsetDateTime confirmedAt) {
    }

    public record SlotCount(int court, LocalTime slotTime, int count) {
    }

    public record BlankRow(int court, LocalTime slotTime, OffsetDateTime observedAt) {
    }

    public List<ConfirmedSlotRow> confirmedSlots(long scheduleId) {
        return jdbc.sql("""
                SELECT s.court_number, s.slot_time, c.play_type, c.confirmed_at
                FROM confirmed_slots s
                JOIN confirmed_sessions c ON c.id = s.session_id
                WHERE s.schedule_id = :scheduleId
                """)
                .param("scheduleId", scheduleId)
                .query((rs, row) -> new ConfirmedSlotRow(
                        rs.getInt("court_number"),
                        rs.getObject("slot_time", LocalTime.class),
                        rs.getString("play_type"),
                        rs.getObject("confirmed_at", OffsetDateTime.class)))
                .list();
    }

    /** Counts reports per covered hour, so a doubles report counts against both of its hours. */
    public List<SlotCount> reportCountsByStatus(long scheduleId, String status) {
        return jdbc.sql("""
                SELECT r.court_number, (r.start_time + make_interval(hours => h.offset_hours)) AS slot_time,
                       COUNT(*) AS report_count
                FROM reports r
                CROSS JOIN LATERAL generate_series(0, r.duration_hours - 1) AS h(offset_hours)
                WHERE r.schedule_id = :scheduleId AND r.status = :status
                GROUP BY r.court_number, slot_time
                """)
                .param("scheduleId", scheduleId)
                .param("status", status)
                .query((rs, row) -> new SlotCount(
                        rs.getInt("court_number"),
                        rs.getObject("slot_time", LocalTime.class),
                        rs.getInt("report_count")))
                .list();
    }

    public List<BlankRow> latestBlankObservations(long scheduleId) {
        return jdbc.sql("""
                SELECT court_number, slot_time, observed_at
                FROM (SELECT DISTINCT ON (court_number, slot_time) court_number, slot_time, observed_state, observed_at
                      FROM sheet_observations
                      WHERE schedule_id = :scheduleId
                      ORDER BY court_number, slot_time, observed_at DESC, id DESC) latest
                WHERE observed_state = 'BLANK'
                """)
                .param("scheduleId", scheduleId)
                .query((rs, row) -> new BlankRow(
                        rs.getInt("court_number"),
                        rs.getObject("slot_time", LocalTime.class),
                        rs.getObject("observed_at", OffsetDateTime.class)))
                .list();
    }

    public void insertBlankObservation(long scheduleId, int court, LocalTime slot, long adminId, OffsetDateTime at) {
        insertObservation(scheduleId, court, slot, "BLANK", adminId, at);
    }

    /** A CLEARED observation hides earlier blank ones, so the slot shows as unknown again. */
    public void insertClearedObservation(long scheduleId, int court, LocalTime slot, long adminId, OffsetDateTime at) {
        insertObservation(scheduleId, court, slot, "CLEARED", adminId, at);
    }

    private void insertObservation(long scheduleId, int court, LocalTime slot, String state, long adminId,
            OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO sheet_observations (schedule_id, court_number, slot_time, observed_state, observed_by, observed_at)
                VALUES (:scheduleId, :court, :slot, :state, :adminId, :at)
                """)
                .param("state", state)
                .param("scheduleId", scheduleId)
                .param("court", court)
                .param("slot", slot)
                .param("adminId", adminId)
                .param("at", at)
                .update();
    }

    private Schedule map(ResultSet rs, int row) throws SQLException {
        return new Schedule(
                rs.getLong("id"),
                rs.getString("venue_name"),
                rs.getObject("schedule_date", LocalDate.class),
                rs.getLong("published_by"),
                rs.getObject("published_at", OffsetDateTime.class));
    }
}
