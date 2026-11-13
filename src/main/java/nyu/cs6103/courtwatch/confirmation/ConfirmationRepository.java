package nyu.cs6103.courtwatch.confirmation;

import java.time.LocalTime;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import nyu.cs6103.courtwatch.report.Report;

@Repository
public class ConfirmationRepository {

    private final JdbcClient jdbc;

    public ConfirmationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long insertSession(Report report, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO confirmed_sessions (schedule_id, source_report_id, court_number, start_time, duration_hours,
                                                play_type, confirmed_at)
                VALUES (:scheduleId, :reportId, :court, :start, :duration, :playType, :at)
                RETURNING id
                """)
                .param("scheduleId", report.scheduleId())
                .param("reportId", report.id())
                .param("court", report.court())
                .param("start", report.startTime())
                .param("duration", report.durationHours())
                .param("playType", report.playType().name())
                .param("at", at)
                .query(Long.class)
                .single();
    }

    /** Throws DuplicateKeyException when another session already holds this court hour. */
    public void insertSlot(long sessionId, long scheduleId, int court, LocalTime slot) {
        jdbc.sql("""
                INSERT INTO confirmed_slots (session_id, schedule_id, court_number, slot_time)
                VALUES (:sessionId, :scheduleId, :court, :slot)
                """)
                .param("sessionId", sessionId)
                .param("scheduleId", scheduleId)
                .param("court", court)
                .param("slot", slot)
                .update();
    }

    /** Throws DuplicateKeyException when the player already has a session that day. */
    public void insertParticipant(long sessionId, long scheduleId, Long accountId, Report.Participant participant) {
        jdbc.sql("""
                INSERT INTO session_participants (session_id, account_id, display_label, position_number,
                                                  schedule_id, permit_number)
                VALUES (:sessionId, :accountId, :label, :position, :scheduleId, :permit)
                """)
                .param("sessionId", sessionId)
                .param("accountId", accountId)
                .param("label", participant.fullName())
                .param("position", participant.position())
                .param("scheduleId", scheduleId)
                .param("permit", participant.permitNumber())
                .update();
    }

    public void setAttendanceTracked(long sessionId, boolean tracked) {
        jdbc.sql("UPDATE confirmed_sessions SET attendance_tracked = :tracked WHERE id = :id")
                .param("id", sessionId)
                .param("tracked", tracked)
                .update();
    }
}
