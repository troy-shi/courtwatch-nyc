package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.ReviewService;
import nyu.cs6103.courtwatch.admin.TranscriptionService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

class ConfirmationRulesTest extends PostgresIntegrationTest {

    @Autowired
    private ReviewService reviews;
    @Autowired
    private TranscriptionService transcriptions;
    @Autowired
    private ConfirmationService confirmations;

    @Test
    void matchingPhotoIsConfirmedAutomaticallyAfterBackgroundProcessing() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");

        long id = submitMatchingSingles(avery, participant(blair), 2, "09:00").reportId();
        assertThat(reportStatus(id)).isEqualTo("PENDING_PROCESSING");
        drainJobs();

        assertThat(reportStatus(id)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM evidence_files WHERE processing_status = 'READY'")).isEqualTo(1);
        // Both players have accounts, so attendance is tracked for this session.
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions WHERE attendance_tracked")).isEqualTo(1);
    }

    @Test
    void photoWithoutTodaysSheetCodeIsTurnedDownWithTheReason() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        Account casey = player("Casey Demo", "TEST-1003");

        long noCode = submitSingles(avery, guest("Guest", "GUEST-1"), 1, "09:00", SyntheticPhotos.unreadable()).reportId();
        long yesterday = submitSingles(blair, guest("Guest", "GUEST-2"), 2, "09:00", sheetPhoto(DAY.minusDays(1))).reportId();
        long forged = submitSingles(casey, guest("Guest", "GUEST-3"), 3, "09:00",
                SyntheticPhotos.sheet("https://courtwatch.test/report.html?v=fort-greene-park&d=" + DAY + "&t=guessed")).reportId();
        drainJobs();

        assertThat(List.of(noCode, yesterday, forged)).allSatisfy(id -> assertThat(reportStatus(id)).isEqualTo("REJECTED"));
        assertThat(reason(noCode)).contains("No QR code");
        assertThat(reason(yesterday)).contains("sheet for " + DAY.minusDays(1));
        assertThat(reason(forged)).contains("not from a CourtWatch sheet");
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions")).isZero();
    }

    @Test
    void photoThatCannotBeProcessedGoesToReviewAndAdministratorCanApprove() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");

        long id = submitSingles(avery, guest("Guest", "GUEST-1"), 1, "11:00", SyntheticPhotos.broken()).reportId();
        drainJobs();
        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");

        ConfirmationService.Result result = reviews.approve(id, admin.id());
        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        assertThat(reportStatus(id)).isEqualTo("CONFIRMED");
    }

    @Test
    void doublesConflictOnSecondHourLeavesNoPartialFirstHour() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");

        // Both sent before either is confirmed. Doubles from 9:00 needs 9:00 and 10:00; once the singles holds 10:00,
        // the doubles must not keep 9:00 either.
        long singles = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 5, "10:00").reportId();
        long doubles = reportService.submit(blair, new ReportService.SubmitCommand(venue().id(), 5, LocalTime.of(9, 0),
                Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(blair), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"), guest("G4", "GUEST-4"))),
                photo(SyntheticPhotos.unreadable())).reportId();
        assertThat(confirmations.confirm(singles, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        ConfirmationService.Result result = confirmations.confirm(doubles, null);

        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFLICT);
        assertThat(reportStatus(doubles)).isEqualTo("CONFLICT");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots WHERE court_number = 5 AND slot_time = '09:00'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM session_participants WHERE permit_number LIKE 'GUEST-%' "
                + "AND permit_number <> 'GUEST-1'")).isZero();
    }

    @Test
    void anHourSomeoneAlreadyHoldsIsRefusedAtOnce() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long held = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 2, "10:00").reportId();
        assertThat(confirmations.confirm(held, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);

        assertThatThrownBy(() -> submitMatchingSingles(blair, guest("Guest", "GUEST-2"), 2, "10:00"))
                .isInstanceOf(ConflictException.class).hasMessage("Court 2 at 10:00 is already booked. Choose another court or time.");
        // Doubles from 9:00 would need 10:00 too.
        assertThatThrownBy(() -> reportService.submit(blair, new ReportService.SubmitCommand(venue().id(), 2, LocalTime.of(9, 0),
                Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(blair), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"), guest("G4", "GUEST-4"))),
                photo(sheetPhoto(DAY)))).isInstanceOf(ConflictException.class);
        assertThat(count("SELECT COUNT(*) FROM reports")).isEqualTo(1);
        // Another court at the same hour is still free.
        assertThat(submitMatchingSingles(blair, guest("Guest", "GUEST-2"), 3, "10:00").status())
                .isEqualTo(Report.Status.PENDING_PROCESSING);
    }

    @Test
    void playerCannotHoldTwoSessionsOnTheSameDay() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");

        long first = submitMatchingSingles(avery, participant(blair), 1, "09:00").reportId();
        long second = submitMatchingSingles(blair, participant(avery), 2, "15:00").reportId();
        assertThat(confirmations.confirm(first, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);

        ConfirmationService.Result result = confirmations.confirm(second, null);
        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFLICT);
        assertThat(result.reason()).contains("already has a confirmed session");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots WHERE court_number = 2")).isZero();

        // The administrator's disputed list names who already plays that day, and where.
        ReviewService.ReviewItem disputed = reviews.list(Report.Status.CONFLICT).stream()
                .filter(item -> item.report().id() == second).findFirst().orElseThrow();
        assertThat(disputed.sameDayBookings()).extracting(ReportRepository.SameDayBooking::permitNumber)
                .containsExactlyInAnyOrder("TEST-1001", "TEST-1002");
        assertThat(disputed.sameDayBookings()).allSatisfy(booking -> {
            assertThat(booking.court()).isEqualTo(1);
            assertThat(booking.startTime()).isEqualTo(LocalTime.of(9, 0));
        });
    }

    @Test
    void reportOutsideVenueIsStoredAsRejectedWithoutBackgroundWork() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");

        ReportService.SubmitResult result = reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 1,
                LocalTime.of(9, 0), Report.PlayType.SINGLES, 1, OUTSIDE_LAT, OUTSIDE_LON,
                List.of(participant(avery), guest("Guest", "GUEST-1"))), photo(sheetPhoto(DAY)));

        assertThat(result.status()).isEqualTo(Report.Status.REJECTED);
        assertThat(result.reason()).isEqualTo("You need to be at Fort Greene Park to send a report.");
        assertThat(count("SELECT COUNT(*) FROM reports")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM background_jobs")).isZero();
    }

    @Test
    void submissionRulesRejectInvalidReports() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");

        // The reporter is not one of the listed players.
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 1, LocalTime.of(9, 0),
                Report.PlayType.SINGLES, 1, INSIDE_LAT, INSIDE_LON, List.of(participant(blair), guest("G", "GUEST-9"))),
                photo(SyntheticPhotos.unreadable()))).isInstanceOf(ApiException.class)
                .hasMessageContaining("playing in");
        // A session that already ended.
        setTime(LocalTime.of(12, 30));
        assertThatThrownBy(() -> submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "11:00"))
                .isInstanceOf(ApiException.class).hasMessageContaining("ended");
        // Doubles cannot run past closing time (22:00).
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 1, LocalTime.of(21, 0),
                Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"), guest("G4", "GUEST-4"))),
                photo(SyntheticPhotos.unreadable()))).isInstanceOf(ApiException.class).hasMessageContaining("end by 22:00");
    }

    @Test
    void transcriptionRecordsBookingsAndBlanksThroughTheSameRules() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        long playerReport = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 6, "13:00").reportId();
        confirmations.confirm(playerReport, null);

        List<TranscriptionService.EntryResult> results = transcriptions.transcribe(venue(), DAY, List.of(
                new TranscriptionService.Entry(6, "13:00", TranscriptionService.RowState.BOOKED, "SINGLES"),
                new TranscriptionService.Entry(6, "14:00", TranscriptionService.RowState.BOOKED, "SINGLES"),
                new TranscriptionService.Entry(6, "15:00", TranscriptionService.RowState.BLANK, null)), admin.id());

        // The transcription cannot overwrite the player's confirmed 13:00 session.
        assertThat(results.get(0).outcome()).isEqualTo("CONFLICT");
        assertThat(results.get(1).outcome()).isEqualTo("CONFIRMED");
        assertThat(results.get(2).outcome()).isEqualTo("OBSERVED_BLANK");
        assertThat(count("SELECT COUNT(*) FROM sheet_observations")).isEqualTo(1);
    }

    private String reason(long reportId) {
        return jdbc.sql("SELECT rejection_reason FROM reports WHERE id = :id").param("id", reportId).query(String.class).single();
    }
}
