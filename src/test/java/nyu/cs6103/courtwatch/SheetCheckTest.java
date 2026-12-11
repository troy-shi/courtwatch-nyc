package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.ReviewService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.ConflictException;

/** A player at the courts says the paper sheet and the app disagree; an administrator makes the app match the sheet. */
class SheetCheckTest extends PostgresIntegrationTest {

    @Autowired
    private ReviewService reviews;

    private ReportService.SubmitResult sheetCheck(Account reporter, int court, String time, Report.Source kind,
            double latitude, byte[] photo) {
        return reportService.reportSheetCheck(reporter, new ReportService.SheetCheckCommand(venue().id(), court,
                LocalTime.parse(time), kind, latitude, INSIDE_LON), photo(photo));
    }

    private int activeSessionsAt(int court, String time) {
        return count("SELECT COUNT(*) FROM confirmed_slots s JOIN confirmed_sessions c ON c.id = s.session_id "
                + "WHERE c.status = 'ACTIVE' AND s.court_number = " + court + " AND s.slot_time = '" + time + "'");
    }

    @Test
    void anHourSignedOnTheSheetButFreeInTheAppIsMarkedBookedAfterReview() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-1");

        long id = sheetCheck(reporter, 2, "10:00", Report.Source.SHEET_SHOWS_BOOKED, INSIDE_LAT, sheetPhoto(DAY)).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        assertThat(activeSessionsAt(2, "10:00")).isZero();
        // The administrator is told: it is counted on its own and in the total on the Admin link.
        assertThat(reviews.inbox()).isEqualTo(new ReviewService.Inbox(1, 0, 0, 0, 1));

        ConfirmationService.Result result = reviews.approve(id, admin.id());
        assertThat(reviews.inbox().total()).isZero();

        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(activeSessionsAt(2, "10:00")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE source = 'ADMIN_TRANSCRIPTION' AND status = 'CONFIRMED'")).isEqualTo(1);
        // Now the hour is taken in the app too, so nobody can book it on top of the sheet.
        assertThatThrownBy(() -> submitMatchingSingles(reporter, guest("Guest", "GUEST-1"), 2, "10:00"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> reviews.approve(id, admin.id())).isInstanceOf(ConflictException.class);
    }

    @Test
    void anHourEmptyOnTheSheetFreesTheWrongBookingAndWarnsItsReporter() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-2");
        Account reporter = player("Rae Reporter", "SC-3");
        long booking = submitMatchingSingles(booker, guest("Guest", "GUEST-2"), 1, "11:00").reportId();
        drainJobs();
        assertThat(reportStatus(booking)).isEqualTo("CONFIRMED");

        long id = sheetCheck(reporter, 1, "11:00", Report.Source.SHEET_SHOWS_EMPTY, INSIDE_LAT, sheetPhoto(DAY)).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        reviews.approve(id, admin.id());

        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(reportStatus(booking)).isEqualTo("REVOKED");
        assertThat(activeSessionsAt(1, "11:00")).isZero();
        // Pending only: it counts after a separate administrator decision, like every other warning.
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + booker.id()
                + " AND warning_type = 'SUSPECTED_FALSE_REPORT' AND status = 'PENDING'")).isEqualTo(1);
    }

    @Test
    void aBookedHourSignedByOtherPlayersOnTheSheetGoesToTheSheetsBooking() {
        Account admin = admin();
        publishDay(admin);
        Account booker = player("Wren Wrongtime", "SC-7");
        Account reporter = player("Rae Reporter", "SC-8");
        long booking = submitMatchingSingles(booker, guest("Guest", "GUEST-4"), 5, "13:00").reportId();
        drainJobs();

        long id = sheetCheck(reporter, 5, "13:00", Report.Source.SHEET_SHOWS_OTHER, INSIDE_LAT, sheetPhoto(DAY)).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        assertThat(reviews.inbox().sheetChecks()).isEqualTo(1);
        reviews.approve(id, admin.id());

        assertThat(reportStatus(id)).isEqualTo("RESOLVED");
        assertThat(reportStatus(booking)).isEqualTo("REVOKED");
        // Still taken, now by the sheet's line, so nobody can book it on top of the sheet.
        assertThat(activeSessionsAt(5, "13:00")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE source = 'ADMIN_TRANSCRIPTION' AND status = 'CONFIRMED'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + booker.id()
                + " AND warning_type = 'SUSPECTED_FALSE_REPORT' AND status = 'PENDING'")).isEqualTo(1);
        // Signed by others only makes sense where the app shows a booking.
        assertThatThrownBy(() -> sheetCheck(reporter, 6, "13:00", Report.Source.SHEET_SHOWS_OTHER, INSIDE_LAT, sheetPhoto(DAY)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already shows as free");
    }

    @Test
    void aSheetCheckMustSayTheOppositeOfTheApp() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-4");
        submitMatchingSingles(player("Bo Booked", "SC-5"), guest("Guest", "GUEST-3"), 3, "12:00");
        drainJobs();

        assertThatThrownBy(() -> sheetCheck(reporter, 3, "12:00", Report.Source.SHEET_SHOWS_BOOKED, INSIDE_LAT, sheetPhoto(DAY)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already shows as booked");
        assertThatThrownBy(() -> sheetCheck(reporter, 4, "12:00", Report.Source.SHEET_SHOWS_EMPTY, INSIDE_LAT, sheetPhoto(DAY)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already shows as free");
    }

    @Test
    void aSheetCheckNeedsTheCourtsAndTodaysSheetLikeABooking() {
        Account admin = admin();
        publishDay(admin);
        Account reporter = player("Rae Reporter", "SC-6");

        ReportService.SubmitResult away = sheetCheck(reporter, 2, "10:00", Report.Source.SHEET_SHOWS_BOOKED, OUTSIDE_LAT,
                sheetPhoto(DAY));
        assertThat(away.status()).isEqualTo(Report.Status.REJECTED);

        long tomorrow = sheetCheck(reporter, 2, "10:00", Report.Source.SHEET_SHOWS_BOOKED, INSIDE_LAT,
                sheetPhoto(DAY.plusDays(1))).reportId();
        drainJobs();
        assertThat(reportStatus(tomorrow)).isEqualTo("REJECTED");
    }
}
