package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.schedule.GridService;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.sse.SseRegistry;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;

class EvidenceAndSseTest extends PostgresIntegrationTest {

    @Autowired
    private EvidenceStorage storage;
    @Autowired
    private SseRegistry registry;
    @Autowired
    private ScheduleEvents events;
    @Autowired
    private GridService grids;
    @Autowired
    private PlatformTransactionManager transactionManager;

    /** Records what the registry sends instead of writing to a real HTTP response. */
    static class RecordingEmitter extends SseEmitter {
        final List<Object> sent = new CopyOnWriteArrayList<>();
        volatile boolean broken;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (broken) {
                throw new IOException("client went away");
            }
            sent.add(builder);
        }
    }

    @Test
    void nonImageUploadIsRejectedAndNothingIsStored() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        MockMultipartFile fake = new MockMultipartFile("photo", "entry.png", "image/png",
                "<script>not an image</script>".getBytes());

        assertThatThrownBy(() -> reportService.submit(avery, new nyu.cs6103.courtwatch.report.ReportService.SubmitCommand(
                venue().id(), 1, java.time.LocalTime.of(9, 0), nyu.cs6103.courtwatch.report.Report.PlayType.SINGLES, 1,
                INSIDE_LAT, INSIDE_LON, List.of(participant(avery), guest("Guest", "GUEST-1"))), fake))
                .isInstanceOf(ApiException.class).hasMessageContaining("JPEG or PNG");
        assertThat(count("SELECT COUNT(*) FROM reports")).isZero();
    }

    @Test
    void storedNamesCannotEscapeTheEvidenceDirectory() {
        assertThatThrownBy(() -> storage.resolve("processed", "../../etc/passwd")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.resolve("processed", "..%2Fsecret.png")).isInstanceOf(ApiException.class);
        assertThat(storage.resolve("processed", "0f1e2d3c-aaaa-bbbb-cccc-123456789abc.png").toString())
                .endsWith("processed/0f1e2d3c-aaaa-bbbb-cccc-123456789abc.png");
    }

    @Test
    void schedulePagesAreNotifiedOnlyAfterCommit() {
        LocalDate date = LocalDate.of(2026, 11, 16);
        RecordingEmitter emitter = new RecordingEmitter();
        registry.register(date, emitter);
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);

        transactions.executeWithoutResult(status -> {
            events.publishAfterCommit(date, "rolled-back");
            status.setRollbackOnly();
        });
        transactions.executeWithoutResult(status -> events.publishAfterCommit(date, "committed"));

        waitUntil(() -> emitter.sent.size() == 1);
        assertThat(emitter.sent).hasSize(1);
    }

    @Test
    void disconnectedClientIsRemovedWithoutAffectingOthers() {
        LocalDate date = LocalDate.of(2026, 11, 17);
        RecordingEmitter healthy = new RecordingEmitter();
        RecordingEmitter gone = new RecordingEmitter();
        gone.broken = true;
        registry.register(date, healthy);
        registry.register(date, gone);

        registry.broadcast(date, "test");

        waitUntil(() -> registry.subscriberCount(date) == 1);
        assertThat(healthy.sent).hasSize(1);
    }

    @Test
    void publicGridShowsStatesWithoutPersonalData() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 2, "09:00");
        submitSingles(player("Blair Sample", "TEST-1002"), guest("Guest", "GUEST-2"), 2, "09:00",
                SyntheticPhotos.entry("Blair Sample", "TEST-1002", 2, "09:00", 0.95));
        drainJobs();
        // Two workers may process the reports in either order; exactly one wins the slot.
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFIRMED'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFLICT'")).isEqualTo(1);

        GridService.Grid grid = grids.build(venue(), DAY);
        assertThat(grid.cells()).hasSize(6 * 13);
        GridService.Cell taken = grid.cells().stream()
                .filter(cell -> cell.court() == 2 && cell.time().equals("09:00")).findFirst().orElseThrow();
        assertThat(taken.state()).isEqualTo(GridService.CellState.CONFIRMED);
        assertThat(taken.conflictingReports()).isEqualTo(1);
        GridService.Cell other = grid.cells().stream()
                .filter(cell -> cell.court() == 1 && cell.time().equals("09:00")).findFirst().orElseThrow();
        // No upload never means available.
        assertThat(other.state()).isEqualTo(GridService.CellState.UNKNOWN);
        assertThat(grid.toString()).doesNotContain("TEST-100").doesNotContain("Avery").doesNotContain("Blair");
    }

    private static void waitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within 5 seconds");
            }
            Thread.onSpinWait();
        }
    }
}
