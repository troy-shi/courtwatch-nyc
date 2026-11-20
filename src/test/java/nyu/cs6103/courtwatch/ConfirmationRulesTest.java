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
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;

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
        assertThat(count("SELECT COUNT(*) FROM ocr_results")).isEqualTo(1);
        // Both players have accounts, so attendance is tracked for this session.
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions WHERE attendance_tracked")).isEqualTo(1);
    }

    @Test
    void entryForAnotherCourtGoesToReviewInsteadOfConfirming() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");

        // The photographed row says court 4, but the player selected court 2.
        long id = submitSingles(avery, guest("Guest", "GUEST-1"), 2, "09:00",
                SyntheticPhotos.entry("Avery Test", "TEST-1001", 4, "09:00", 0.95)).reportId();
        drainJobs();

        assertThat(reportStatus(id)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.sql("SELECT rejection_reason FROM reports WHERE id = :id").param("id", id)
                .query(String.class).single()).contains("court");
    }

    @Test
    void unreadablePhotoGoesToReviewAndAdministratorCanApprove() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");

        long id = submitSingles(avery, guest("Guest", "GUEST-1"), 1, "11:00", SyntheticPhotos.unreadable()).reportId();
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

        long singles = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 5, "10:00").reportId();
        assertThat(confirmations.confirm(singles, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);

        // Doubles from 9:00 needs 9:00 and 10:00; 10:00 is taken, so 9:00 must not stay claimed.
        long doubles = reportService.submit(blair, new ReportService.SubmitCommand(venue().id(), 5, LocalTime.of(9, 0),
                Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(blair), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"), guest("G4", "GUEST-4")),
                siteCode(blair, 5, "09:00").id()), photo(SyntheticPhotos.unreadable())).reportId();
        ConfirmationService.Result result = confirmations.confirm(doubles, null);

        assertThat(result.outcome()).isEqualTo(ConfirmationService.Outcome.CONFLICT);
        assertThat(reportStatus(doubles)).isEqualTo("CONFLICT");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots WHERE court_number = 5 AND slot_time = '09:00'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM session_participants WHERE permit_number LIKE 'GUEST-%' "
                + "AND permit_number <> 'GUEST-1'")).isZero();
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
    }

    @Test
    void reportOutsideVenueIsStoredAsRejectedWithoutBackgroundWork() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");

        ReportService.SubmitResult result = reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 1,
                LocalTime.of(9, 0), Report.PlayType.SINGLES, 1, OUTSIDE_LAT, OUTSIDE_LON,
                List.of(participant(avery), guest("Guest", "GUEST-1")), siteCode(avery, 1, "09:00").id()),
                photo(SyntheticPhotos.entry("Avery Test", "TEST-1001", 1, "09:00", 0.95)));

        assertThat(result.status()).isEqualTo(Report.Status.REJECTED);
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
                Report.PlayType.SINGLES, 1, INSIDE_LAT, INSIDE_LON, List.of(participant(blair), guest("G", "GUEST-9")), null),
                photo(SyntheticPhotos.unreadable()))).isInstanceOf(ApiException.class)
                .hasMessageContaining("playing in");
        // A session that already ended.
        setTime(LocalTime.of(12, 30));
        assertThatThrownBy(() -> submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "11:00"))
                .isInstanceOf(ApiException.class).hasMessageContaining("ended");
        // Doubles cannot run past closing time.
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 1, LocalTime.of(19, 0),
                Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"), guest("G4", "GUEST-4")), null),
                photo(SyntheticPhotos.unreadable()))).isInstanceOf(ApiException.class);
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
}
