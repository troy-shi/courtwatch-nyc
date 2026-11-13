package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.attendance.CheckInService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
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

    private long confirmedSession(Account reporter, Account partner, String time) {
        long reportId = submitMatchingSingles(reporter, participant(partner), 1, time).reportId();
        ConfirmationService.Result result = confirmations.confirm(reportId, null);
        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        return result.sessionId();
    }
}
