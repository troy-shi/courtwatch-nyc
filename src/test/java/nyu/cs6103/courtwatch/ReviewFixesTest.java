package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.zip.CRC32;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.ReviewService;
import nyu.cs6103.courtwatch.admin.TranscriptionService;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;

/** Regression tests for the findings of the 2026-11-20 code review (issue #1). */
class ReviewFixesTest extends PostgresIntegrationTest {

    @Autowired
    private ReviewService reviews;
    @Autowired
    private TranscriptionService transcriptions;
    @Autowired
    private ConfirmationService confirmations;
    @Autowired
    private AttendanceScheduler attendanceScheduler;

    @Test
    void imageDeclaringHugeDimensionsIsRefusedBeforeDecoding() throws IOException {
        Path bomb = Files.createTempFile("bomb", ".png");
        try {
            Files.write(bomb, pngHeader(30_000, 30_000));
            assertThatThrownBy(() -> EvidenceProcessor.readBounded(bomb))
                    .isInstanceOf(IOException.class).hasMessageContaining("too large");
        } finally {
            Files.deleteIfExists(bomb);
        }
    }

    @Test
    void reportWhoseProcessingNeverFinishesEndsUpWaitingForReview() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        long reportId = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "09:00").reportId();
        // A worker that died on its last attempt (for example out of memory) left the job RUNNING.
        jdbc.sql("UPDATE background_jobs SET status = 'RUNNING', claimed_at = :at, attempts = 3")
                .param("at", OffsetDateTime.now().minusHours(1)).update();

        drainJobs();

        assertThat(jdbc.sql("SELECT status FROM background_jobs").query(String.class).single()).isEqualTo("FAILED");
        assertThat(reportStatus(reportId)).isEqualTo("PENDING_REVIEW");
        assertThat(reviews.list(Report.Status.PENDING_REVIEW)).extracting(item -> item.report().id()).contains(reportId);
    }

    @Test
    void approvalAfterTheStartDoesNotTrackAttendanceOrAskForCheckIn() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = submitSingles(avery, participant(blair), 1, "09:00", SyntheticPhotos.plainPng("photo")).reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("PENDING_REVIEW");

        setTime(LocalTime.of(9, 30));
        assertThat(reviews.approve(reportId, admin.id()).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        drainJobs();
        setTime(LocalTime.of(10, 5));
        attendanceScheduler.enqueueDueEvaluations();
        drainJobs();

        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions WHERE attendance_tracked")).isZero();
        assertThat(count("SELECT COUNT(*) FROM warnings")).isZero();
        assertThat(mailer.messages()).isNotEmpty().noneMatch(message -> message.text().contains("Check in"));
    }

    @Test
    void transcriptionWithOneBadRowSavesNothing() {
        Account admin = admin();
        publishDay(admin);
        assertThatThrownBy(() -> transcriptions.transcribe(venue(), DAY, List.of(
                new TranscriptionService.Entry(1, "10:00", TranscriptionService.RowState.BOOKED, "SINGLES"),
                new TranscriptionService.Entry(2, "11:00", TranscriptionService.RowState.BLANK, null),
                new TranscriptionService.Entry(3, "08:30", TranscriptionService.RowState.BOOKED, "SINGLES")), admin.id()))
                .isInstanceOf(ApiException.class).hasMessageContaining("Row 3");
        assertThat(count("SELECT COUNT(*) FROM reports")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sheet_observations")).isZero();
    }

    @Test
    void retryAfterOneFailedRecipientDoesNotEmailTheOthersAgain() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        mailer.failOnceFor(blair.email());
        long reportId = submitMatchingSingles(avery, participant(blair), 1, "09:00").reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        jdbc.sql("UPDATE background_jobs SET available_at = now() - interval '1 second' WHERE status = 'PENDING'").update();
        drainJobs();

        assertThat(mailer.messages()).filteredOn(message -> message.subject().contains("confirmed"))
                .extracting(message -> message.to()).containsExactlyInAnyOrder(avery.email(), blair.email());
    }

    @Test
    void disabledPlayersAreNotWarnedForMissedCheckIns() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = submitMatchingSingles(avery, participant(blair), 1, "10:00").reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        jdbc.sql("UPDATE accounts SET status = 'DISABLED' WHERE id = :id").param("id", blair.id()).update();

        setTime(LocalTime.of(11, 1));
        attendanceScheduler.enqueueDueEvaluations();
        drainJobs();

        assertThat(jdbc.sql("SELECT account_id FROM warnings").query(Long.class).list()).containsExactly(avery.id());
    }

    @Test
    void changingPlayersKeepsTheEarlierListForReview() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        long reportId = submitSingles(avery, guest("Guest One", "GUEST-1"), 1, "09:00",
                SyntheticPhotos.plainPng("photo")).reportId();
        drainJobs();

        reportService.editParticipants(avery, reportId, List.of(participant(avery), guest("Guest Two", "GUEST-2")));

        assertThat(count("SELECT COUNT(*) FROM report_participants")).isEqualTo(4);
        ReviewService.ReviewItem item = reviews.list(Report.Status.PENDING_REVIEW).get(0);
        assertThat(item.participants()).extracting(Report.Participant::permitNumber).containsExactly("TEST-1001", "GUEST-2");
        assertThat(item.replacedParticipants()).extracting(Report.Participant::permitNumber)
                .containsExactly("TEST-1001", "GUEST-1");
        assertThat(jdbc.sql("SELECT details FROM audit_events WHERE event_type = 'REPORT_PLAYERS_CHANGED'")
                .query(String.class).single()).contains("Guest One").contains("Guest Two");
    }

    /** A minimal PNG whose header claims the given size; decoding it for real would need gigabytes. */
    private static byte[] pngHeader(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        ByteBuffer ihdr = ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 8).put((byte) 2)
                .put((byte) 0).put((byte) 0).put((byte) 0);
        chunk(out, "IHDR", ihdr.array());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        out.write(ByteBuffer.allocate(4).putInt(data.length).array());
        byte[] typeBytes = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }
}
