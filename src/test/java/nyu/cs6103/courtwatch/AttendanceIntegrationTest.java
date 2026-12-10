package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.attendance.CheckInService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.warning.WarningRepository;
import nyu.cs6103.courtwatch.warning.WarningService;
import nyu.cs6103.courtwatch.web.ApiException;

class AttendanceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private ConfirmationService confirmations;
    @Autowired
    private CheckInService checkIns;
    @Autowired
    private AttendanceScheduler attendanceScheduler;
    @Autowired
    private WarningService warnings;
    @Autowired
    private WarningRepository warningRows;
    @Autowired
    private ReportRepository reportRows;

    @Test
    void checkInCountsOnlyStrictlyInsideTheSessionWindowAndOnlyOnce() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long sessionId = confirmedSession(avery, blair, "10:00");

        setTime(LocalTime.of(9, 59));
        assertThat(checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON).accepted()).isFalse();
        // Exactly at the start does not count: the rule is strictly after the start.
        setTime(LocalTime.of(10, 0));
        assertThat(checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON).accepted()).isFalse();

        setTime(LocalTime.of(10, 0, 1));
        assertThat(checkIns.checkIn(avery.id(), sessionId, OUTSIDE_LAT, OUTSIDE_LON).accepted()).isFalse();
        CheckInService.CheckInResult first = checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON);
        CheckInService.CheckInResult again = checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON);
        assertThat(first.accepted()).isTrue();
        assertThat(first.alreadyCheckedIn()).isFalse();
        assertThat(again.accepted()).isTrue();
        assertThat(again.alreadyCheckedIn()).isTrue();

        setTime(LocalTime.of(10, 59, 59));
        assertThat(checkIns.checkIn(blair.id(), sessionId, INSIDE_LAT, INSIDE_LON).accepted()).isTrue();
        // Exactly at the end does not count either.
        setTime(LocalTime.of(11, 0));
        assertThat(checkIns.checkIn(blair.id(), sessionId, OUTSIDE_LAT, OUTSIDE_LON).reason()).contains("ended");

        assertThat(count("SELECT COUNT(*) FROM check_ins WHERE accepted")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM check_ins WHERE NOT accepted")).isEqualTo(4);
    }

    @Test
    void onlyListedPlayersCanCheckIn() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        Account outsider = player("Casey Demo", "TEST-1003");
        long sessionId = confirmedSession(avery, blair, "10:00");
        setTime(LocalTime.of(10, 10));

        assertThatThrownBy(() -> checkIns.checkIn(outsider.id(), sessionId, INSIDE_LAT, INSIDE_LON))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void missedCheckInCreatesOnePendingWarningThatOnlyAnAdministratorCanConfirm() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long sessionId = confirmedSession(avery, blair, "10:00");

        setTime(LocalTime.of(10, 15));
        checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON);

        setTime(LocalTime.of(10, 59));
        assertThat(attendanceScheduler.enqueueDueEvaluations()).isZero();
        setTime(LocalTime.of(11, 1));
        assertThat(attendanceScheduler.enqueueDueEvaluations()).isEqualTo(1);
        // A second scan and a second drain must not duplicate the job or the warning.
        assertThat(attendanceScheduler.enqueueDueEvaluations()).isZero();
        drainJobs();
        drainJobs();

        assertThat(count("SELECT COUNT(*) FROM warnings")).isEqualTo(1);
        long warningId = jdbc.sql("SELECT id FROM warnings WHERE account_id = :id AND status = 'PENDING'")
                .param("id", blair.id()).query(Long.class).single();

        warnings.explain(warningId, blair.id(), "I was there but my phone had no signal.");
        assertThat(jdbc.sql("SELECT status FROM warnings WHERE id = :id").param("id", warningId)
                .query(String.class).single()).isEqualTo("EXPLAINED");
        assertThatThrownBy(() -> warnings.explain(warningId, avery.id(), "Not my warning"))
                .isInstanceOf(ApiException.class);

        assertThat(warnings.decide(warningId, admin.id(), WarningService.Decision.CONFIRM)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM audit_events WHERE event_type = 'WARNING_CONFIRMED'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'NOTIFY_WARNING_DECISION'"))
                .isEqualTo(1);
        assertThatThrownBy(() -> warnings.decide(warningId, admin.id(), WarningService.Decision.DISMISS))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void playersAreRemindedFiveMinutesBeforeTheStartAndWhenCheckInOpensOnce() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        confirmedSession(avery, blair, "10:00");
        // A partner without an account means no check-in, so no reminders either.
        Account casey = player("Casey Demo", "TEST-1003");
        confirmations.confirm(submitMatchingSingles(casey, guest("G", "GUEST-1"), 2, "10:00").reportId(), null);
        drainJobs();
        mailer.reset();

        setTime(LocalTime.of(9, 54));
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isZero();
        setTime(LocalTime.of(9, 55));
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isOne();
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isZero();
        drainJobs();
        assertThat(mailer.messages()).extracting(m -> m.to() + " " + m.subject()).containsExactly(
                "test-1001@courtwatch.test CourtWatch NYC: check-in opens at 10:00",
                "test-1002@courtwatch.test CourtWatch NYC: check-in opens at 10:00");

        mailer.reset();
        setTime(LocalTime.of(10, 0));
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isOne();
        setTime(LocalTime.of(10, 30));
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isZero();
        drainJobs();
        assertThat(mailer.messages()).hasSize(2).allMatch(m -> m.subject().equals("CourtWatch NYC: check in now")
                && m.text().contains("Check in before 11:00"));
        setTime(LocalTime.of(11, 0));
        assertThat(attendanceScheduler.enqueueCheckInReminders()).isZero();
    }

    @Test
    void threeConfirmedWarningsOfAnyKindPauseReportingForSevenDaysAfterTheLatest() {
        Account admin = admin();
        long scheduleId = publishDay(admin).id();
        Account avery = player("Avery Test", "TEST-1001");
        // A missed check-in and suspected false reports add up to the same count.
        confirmMissedCheckIn(avery, player("Blair Sample", "TEST-1002"), admin);
        confirmSuspectedFalseReport(avery, admin, scheduleId, 2);
        assertThat(warnings.reportingPausedUntil(avery.id())).isEmpty();
        siteCode(avery, 1, "10:00");

        setTime(LocalTime.of(9, 0));
        confirmSuspectedFalseReport(avery, admin, scheduleId, 3);
        assertThatThrownBy(() -> siteCode(avery, 1, "11:00")).isInstanceOf(ApiException.class)
                .hasMessageContaining("paused until Nov 23, 9:00 AM");
        assertThatThrownBy(() -> submitMatchingSingles(avery, guest("G", "GUEST-1"), 2, "11:00"))
                .hasMessageContaining("paused");

        adjustableClock().freezeAt(DAY.plusDays(7).atTime(8, 59).atZone(venueZone));
        assertThat(warnings.reportingPausedUntil(avery.id())).isPresent();
        adjustableClock().freezeAt(DAY.plusDays(7).atTime(9, 0).atZone(venueZone));
        assertThat(warnings.reportingPausedUntil(avery.id())).isEmpty();
    }

    @Test
    void aConfirmedWarningCanBeAppealedOnceAndTheAppealDecisionIsFinal() {
        Account admin = admin();
        long scheduleId = publishDay(admin).id();
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        confirmSuspectedFalseReport(avery, admin, scheduleId, 1);
        long second = confirmSuspectedFalseReport(avery, admin, scheduleId, 2);
        long third = confirmSuspectedFalseReport(avery, admin, scheduleId, 3);
        assertThat(warnings.reportingPausedUntil(avery.id())).isPresent();

        // Only the warned player may appeal, and an open appeal still counts.
        assertThatThrownBy(() -> warnings.appeal(third, blair.id(), "Not my warning")).isInstanceOf(ApiException.class);
        warnings.appeal(third, avery.id(), "I played on court 3 with my partner; the photo was blurry.");
        assertThat(warningStatus(third)).isEqualTo("APPEALED");
        assertThat(warnings.reportingPausedUntil(avery.id())).isPresent();
        assertThatThrownBy(() -> warnings.appeal(third, avery.id(), "Again")).hasMessageContaining("already appealed");

        // Overturned: it no longer counts, so the pause lifts, and the decision is final.
        assertThat(warnings.decide(third, admin.id(), WarningService.Decision.DISMISS)).isEqualTo("DISMISSED");
        assertThat(warnings.reportingPausedUntil(avery.id())).isEmpty();
        assertThat(count("SELECT COUNT(*) FROM audit_events WHERE event_type = 'WARNING_APPEAL_OVERTURNED'")).isOne();
        assertThatThrownBy(() -> warnings.appeal(third, avery.id(), "Again")).hasMessageContaining("already appealed");
        assertThatThrownBy(() -> warnings.decide(third, admin.id(), WarningService.Decision.CONFIRM))
                .hasMessageContaining("already been decided");

        // Upheld later in the day: it counts again from its original confirmation time, and the player is told.
        OffsetDateTime confirmedAt = decidedAt(second);
        setTime(LocalTime.of(12, 0));
        warnings.appeal(second, avery.id(), "Please look at the photo again.");
        assertThat(warnings.decide(second, admin.id(), WarningService.Decision.CONFIRM)).isEqualTo("CONFIRMED");
        assertThat(decidedAt(second)).isEqualTo(confirmedAt);
        drainJobs();
        assertThat(mailer.messages()).anySatisfy(message -> assertThat(message.text()).contains("after your appeal"));
    }

    private String warningStatus(long warningId) {
        return jdbc.sql("SELECT status FROM warnings WHERE id = :id").param("id", warningId).query(String.class).single();
    }

    private OffsetDateTime decidedAt(long warningId) {
        return jdbc.sql("SELECT decided_at FROM warnings WHERE id = :id").param("id", warningId)
                .query((rs, row) -> rs.getObject(1, OffsetDateTime.class)).single();
    }

    /** A report the administrator rejected as suspected false, with its warning confirmed now; returns the warning. */
    private long confirmSuspectedFalseReport(Account reporter, Account admin, long scheduleId, int court) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        long reportId = reportRows.insert(new ReportRepository.NewReport(scheduleId, reporter.id(), court,
                LocalTime.of(8, 0), Report.PlayType.SINGLES, 1, null, null, true, null, Report.Status.REJECTED, null,
                Report.Source.PLAYER, now));
        warningRows.insertReportWarning(reportId, reporter.id(), "SUSPECTED_FALSE_REPORT", now);
        long warningId = jdbc.sql("SELECT id FROM warnings WHERE report_id = :id").param("id", reportId)
                .query(Long.class).single();
        warnings.decide(warningId, admin.id(), WarningService.Decision.CONFIRM);
        return warningId;
    }

    /** A session the player missed, with its missed check-in warning confirmed now. */
    private void confirmMissedCheckIn(Account player, Account partner, Account admin) {
        long sessionId = confirmedSession(player, partner, "14:00");
        warningRows.insertSessionWarning(sessionId, player.id(), "MISSED_CHECK_IN", OffsetDateTime.now(clock));
        long warningId = jdbc.sql("SELECT id FROM warnings WHERE session_id = :id").param("id", sessionId)
                .query(Long.class).single();
        warnings.decide(warningId, admin.id(), WarningService.Decision.CONFIRM);
    }

    @Test
    void tenSimultaneousCheckInsByOnePlayerRecordExactlyOne() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        long sessionId = confirmedSession(avery, player("Blair Sample", "TEST-1002"), "10:00");
        setTime(LocalTime.of(10, 5));

        List<CheckInService.CheckInResult> results = runTogether(10,
                () -> checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON));

        assertThat(results).allMatch(CheckInService.CheckInResult::accepted);
        assertThat(results).filteredOn(result -> !result.alreadyCheckedIn()).hasSize(1);
        assertThat(count("SELECT COUNT(*) FROM check_ins WHERE accepted")).isEqualTo(1);
    }

    private long confirmedSession(Account reporter, Account partner, String time) {
        long reportId = submitMatchingSingles(reporter, participant(partner), 1, time).reportId();
        ConfirmationService.Result result = confirmations.confirm(reportId, null);
        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        return result.sessionId();
    }
}
