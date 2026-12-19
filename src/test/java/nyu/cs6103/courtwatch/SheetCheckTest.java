package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.ReviewService;
import nyu.cs6103.courtwatch.attendance.AttendanceRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.warning.WarningService;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/** A player at the courts says the paper sheet and the app disagree; an administrator makes the app match the sheet. */
class SheetCheckTest extends PostgresIntegrationTest {

    @Autowired
    private ReviewService reviews;

    @Autowired
    private AttendanceRepository attendance;

    @Autowired
    private ConfirmationService confirmations;

    private ReportService.SubmitResult sheetCheck(Account reporter, int court, String time, double latitude, byte[] photo) {
        return reportService.reportSheetCheck(reporter, new ReportService.SheetCheckCommand(venue().id(), court,
                LocalTime.parse(time), "Please look at this line.", latitude, INSIDE_LON), photo(photo));
    }

    /** A check that passed the location and QR checks and now waits for the administrator. */
    private long waitingCheck(Account reporter, int court, String time) {
        long id = sheetCheck(reporter, court, time, INSIDE_LAT, sheetPhoto(DAY)).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        return id;
    }

    private long confirmedBooking(Account booker, int court, String time) {
        long id = submitMatchingSingles(booker, guest("Guest", "GUEST-" + court), court, time).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("CONFIRMED");
        return id;
    }

    /** What the administrator sees next to the photo: who holds the hour in the app now. */
    private ReportRepository.Booking shownBooking(long checkId) {
        return reviews.list(Report.Status.PENDING_REVIEW).stream().filter(item -> item.report().id() == checkId)
                .findFirst().orElseThrow().booking();
    }

    private int activeSessionsAt(int court, String time) {
        return count("SELECT COUNT(*) FROM confirmed_slots s JOIN confirmed_sessions c ON c.id = s.session_id "
                + "WHERE c.status = 'ACTIVE' AND s.court_number = " + court + " AND s.slot_time = '" + time + "'");
    }

    private static WarningService.NewWarning warn(Account account, WarningService.Reason reason) {
        return new WarningService.NewWarning(account.id(), reason, "Please read the sheet first.");
    }

    private int confirmedWarnings(Account account, WarningService.Reason reason) {
        return count("SELECT COUNT(*) FROM warnings WHERE account_id = " + account.id() + " AND warning_type = '" + reason
                + "' AND status = 'CONFIRMED' AND comment = 'Please read the sheet first.'");
    }

    @Test
    void anHourSignedOnTheSheetButFreeInTheAppIsMarkedBookedAfterReview() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-1");

        long id = waitingCheck(reporter, 2, "10:00");
        assertThat(activeSessionsAt(2, "10:00")).isZero();
        assertThat(shownBooking(id)).isNull();
        // The administrator is told: it is counted on its own and in the total on the Admin link.
        assertThat(reviews.inbox()).isEqualTo(new ReviewService.Inbox(1, 0, 0, 0, 1));

        reviews.markBooked(id, admin.id());

        assertThat(reviews.inbox().total()).isZero();
        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(activeSessionsAt(2, "10:00")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE source = 'ADMIN_TRANSCRIPTION' AND status = 'CONFIRMED'")).isEqualTo(1);
        // Now the hour is taken in the app too, so nobody can book it on top of the sheet.
        assertThatThrownBy(() -> submitMatchingSingles(reporter, guest("Guest", "GUEST-1"), 2, "10:00"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> reviews.markBooked(id, admin.id()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void markingBookedKeepsTheNamesTheAdministratorReadOnTheSheet() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-1");
        Account ana = player("Ana Sheet", "SC-2");

        long id = waitingCheck(reporter, 3, "11:00");
        reviews.markBooked(id, admin.id(), Report.PlayType.SINGLES, 1,
                List.of(new Report.Participant(1, " Ana Sheet ", "sc-2"), new Report.Participant(2, "Sam Visitor", "VISITOR-9")));

        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(activeSessionsAt(3, "11:00")).isEqualTo(1);
        // The permit is matched to Ana's account, so the booking is hers; the visitor has no account.
        assertThat(count("SELECT COUNT(*) FROM session_participants WHERE account_id = " + ana.id()
                + " AND permit_number = 'SC-2' AND released_at IS NULL")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM session_participants WHERE permit_number = 'VISITOR-9' AND account_id IS NULL"))
                .isEqualTo(1);
    }

    @Test
    void markingBookedRefusesAPlayerWhoAlreadyPlaysThatDayAndSavesNothing() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-1");
        Account bea = player("Bea Twice", "SC-3");
        confirmedBooking(bea, 1, "09:00");

        long id = waitingCheck(reporter, 4, "11:00");
        assertThatThrownBy(() -> reviews.markBooked(id, admin.id(), Report.PlayType.SINGLES, 1,
                List.of(new Report.Participant(1, "Bea Twice", "SC-3"))))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already has Court 1 at 09:00");
        assertThatThrownBy(() -> reviews.markBooked(id, admin.id(), Report.PlayType.SINGLES, 1,
                List.of(new Report.Participant(1, "Pat One", "SC-8"), new Report.Participant(2, "Pat Two", "sc-8"))))
                .isInstanceOf(ApiException.class).hasMessageContaining("different permit");

        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        assertThat(activeSessionsAt(4, "11:00")).isZero();
        assertThat(count("SELECT COUNT(*) FROM reports WHERE source = 'ADMIN_TRANSCRIPTION'")).isZero();
    }

    @Test
    void aMismatchWarnsTheChosenPlayerAndKeepsTheBooking() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-2");
        long booking = confirmedBooking(booker, 1, "11:00");
        long id = waitingCheck(player("Rae Reporter", "SC-3"), 1, "11:00");

        ReportRepository.Booking shown = shownBooking(id);
        assertThat(shown.reporterId()).isEqualTo(booker.id());
        assertThat(shown.reporterPermit()).isEqualTo("SC-2");
        assertThat(shown.byPlayer()).isTrue();
        // The hour is taken already, so there is nothing to mark booked.
        assertThatThrownBy(() -> reviews.markBooked(id, admin.id())).isInstanceOf(ConflictException.class);
        reviews.warn(id, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), shown.sessionId(), null);

        // The check was right; the booking stays, because the app cannot read which line the player really signed.
        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(reportStatus(booking)).isEqualTo("CONFIRMED");
        assertThat(activeSessionsAt(1, "11:00")).isEqualTo(1);
        // The warning counts at once, nothing is left to decide, and the player is told.
        assertThat(confirmedWarnings(booker, WarningService.Reason.SHEET_MISMATCH)).isEqualTo(1);
        assertThat(reviews.inbox().total()).isZero();
        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'NOTIFY_WARNING_DECISION'")).isEqualTo(1);
        // A second click warns nobody twice.
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), shown.sessionId(), null))
                .isInstanceOf(ConflictException.class);
    }

    private static SessionChangeService.MoveTo to(int court, String time) {
        return new SessionChangeService.MoveTo(court, LocalTime.parse(time));
    }

    @Test
    void anAdministratorWhoSeesTheRightLineMovesTheBookingThere() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-20");
        Account partner = player("Pat Partner", "SC-21");
        long booking = submitMatchingSingles(booker, participant(partner), 6, "10:00").reportId();
        drainJobs();
        long id = waitingCheck(player("Rae Reporter", "SC-22"), 6, "10:00");
        assertThat(attendance.sessionsFor(booker.id(), DAY).get(0).sheetMismatch()).isFalse();

        reviews.warn(id, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), shownBooking(id).sessionId(), to(1, "11:00"));

        assertThat(activeSessionsAt(6, "10:00")).isZero();
        assertThat(activeSessionsAt(1, "11:00")).isEqualTo(1);
        assertThat(reportStatus(booking)).isEqualTo("CONFIRMED");
        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(confirmedWarnings(booker, WarningService.Reason.SHEET_MISMATCH)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'NOTIFY_SESSION_MOVED'")).isEqualTo(1);
        // Both players are told at check-in where to go; only the one the administrator chose has a warning.
        for (Account player : List.of(booker, partner)) {
            AttendanceRepository.MySession mine = attendance.sessionsFor(player.id(), DAY).get(0);
            assertThat(mine.court()).isEqualTo(1);
            assertThat(mine.startTime()).isEqualTo("11:00");
            assertThat(mine.movedFrom()).isEqualTo("Court 6 at 10:00");
            assertThat(mine.sheetMismatch()).isTrue();
        }
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + partner.id())).isZero();
        // The hour it left can really be booked again.
        confirmedBooking(player("Nia Next", "SC-23"), 6, "10:00");
    }

    @Test
    void keepingTheBookingStillTellsThePlayerAtCheckIn() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-24");
        confirmedBooking(booker, 6, "10:00");
        long first = waitingCheck(player("Rae Reporter", "SC-25"), 6, "10:00");
        long second = waitingCheck(player("Sam Second", "SC-26"), 6, "10:00");
        long session = shownBooking(first).sessionId();

        reviews.warn(first, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), session, null);

        AttendanceRepository.MySession mine = attendance.sessionsFor(booker.id(), DAY).get(0);
        assertThat(mine.court()).isEqualTo(6);
        assertThat(mine.sheetMismatch()).isTrue();
        assertThat(mine.movedFrom()).isNull();
        // Two players saw the same mistake: it is one mistake, so one warning.
        assertThatThrownBy(() -> reviews.warn(second, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), session, null))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already has a warning");
        assertThat(confirmedWarnings(booker, WarningService.Reason.SHEET_MISMATCH)).isEqualTo(1);
        assertThat(reportStatus(second)).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void aMoveThatCannotHappenChangesNothingAndWarnsNobody() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-30");
        confirmedBooking(booker, 6, "10:00");
        confirmedBooking(player("Tia Taken", "SC-31"), 1, "10:00");
        long id = waitingCheck(player("Rae Reporter", "SC-32"), 6, "10:00");
        long session = shownBooking(id).sessionId();
        WarningService.NewWarning warning = warn(booker, WarningService.Reason.SHEET_MISMATCH);

        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session, to(1, "10:00")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already booked");
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session, to(99, "10:00"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session, to(6, "10:00"))).isInstanceOf(ApiException.class);
        // The administrator was looking at another booking than the one there now.
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session + 1000, to(2, "10:00")))
                .isInstanceOf(ConflictException.class);
        setTime(LocalTime.of(10, 30));
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session, to(2, "09:00"))).isInstanceOf(ApiException.class);
        setTime(LocalTime.of(11, 1));
        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warning, session, to(2, "12:00"))).isInstanceOf(ApiException.class);

        assertThat(activeSessionsAt(6, "10:00")).isEqualTo(1);
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        assertThat(count("SELECT COUNT(*) FROM warnings")).isZero();
        // Too late to move, but a warning alone is still possible.
        reviews.warn(id, admin.id(), warning, session, null);
        assertThat(confirmedWarnings(booker, WarningService.Reason.SHEET_MISMATCH)).isEqualTo(1);
    }

    @Test
    void aMoveAndANewBookingForTheSameHourNeverBothGetIt() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-40");
        confirmedBooking(booker, 6, "10:00");
        long id = waitingCheck(player("Rae Reporter", "SC-41"), 6, "10:00");
        long session = shownBooking(id).sessionId();
        long rival = submitMatchingSingles(player("Rory Rival", "SC-42"), guest("Guest", "GUEST-42"), 1, "10:00").reportId();

        boolean moved = runTogether(List.<Callable<Boolean>>of(() -> {
            try {
                reviews.warn(id, admin.id(), warn(booker, WarningService.Reason.SHEET_MISMATCH), session, to(1, "10:00"));
                return true;
            } catch (ConflictException lost) {
                return false;
            }
        }, () -> {
            confirmations.confirm(rival, null);
            return true;
        })).get(0);

        assertThat(activeSessionsAt(1, "10:00")).isEqualTo(1);
        assertThat(reportStatus(rival)).isEqualTo(moved ? "CONFLICT" : "CONFIRMED");
        // Losing the race leaves the booking where it was, without a warning.
        assertThat(activeSessionsAt(6, "10:00")).isEqualTo(moved ? 0 : 1);
        assertThat(confirmedWarnings(booker, WarningService.Reason.SHEET_MISMATCH)).isEqualTo(moved ? 1 : 0);
    }

    @Test
    void aWrongCheckIsTurnedDownAndItsSenderWarned() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-12");
        long id = waitingCheck(reporter, 4, "12:00");

        assertThatThrownBy(() -> reviews.warn(id, admin.id(), warn(admin, WarningService.Reason.SUSPECTED_FALSE_REPORT), null, null))
                .isInstanceOf(ApiException.class);
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        reviews.warn(id, admin.id(), warn(reporter, WarningService.Reason.SUSPECTED_FALSE_REPORT), null, null);

        assertThat(reportStatus(id)).isEqualTo("REJECTED");
        assertThat(confirmedWarnings(reporter, WarningService.Reason.SUSPECTED_FALSE_REPORT)).isEqualTo(1);
        assertThat(reviews.inbox().total()).isZero();
    }

    @Test
    void aSheetCheckNeedsTheCourtsAndTodaysSheetLikeABooking() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-6");

        ReportService.SubmitResult away = sheetCheck(reporter, 2, "10:00", OUTSIDE_LAT, sheetPhoto(DAY));
        assertThat(away.status()).isEqualTo(Report.Status.REJECTED);

        long tomorrow = sheetCheck(reporter, 2, "10:00", INSIDE_LAT, sheetPhoto(DAY.plusDays(1))).reportId();
        drainJobs();
        assertThat(reportStatus(tomorrow)).isEqualTo("REJECTED");
    }
}
