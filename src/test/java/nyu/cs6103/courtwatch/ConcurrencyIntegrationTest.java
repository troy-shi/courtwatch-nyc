package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;

/**
 * Fifty players race for the same court hour. Each task waits on a shared start latch so the
 * database work really overlaps, and each call crosses its own transaction boundary.
 */
class ConcurrencyIntegrationTest extends PostgresIntegrationTest {

    private static final int CLIENTS = 50;

    @Autowired
    private ConfirmationService confirmations;

    @Test
    void fiftyConcurrentReportSubmissionsAreAllRetained() throws Exception {
        publishDay(admin());
        List<Account> players = players();

        List<Long> ids = runTogether(players.stream().<Callable<Long>>map(player -> () -> {
            ReportService.SubmitResult result = submitMatchingSingles(player, guest("Guest " + player.id(),
                    "GUEST-" + player.id()), 3, "10:00");
            return result.reportId();
        }).toList());

        assertThat(ids).hasSize(CLIENTS).doesNotHaveDuplicates();
        assertThat(count("SELECT COUNT(*) FROM reports")).isEqualTo(CLIENTS);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'PENDING_PROCESSING'")).isEqualTo(CLIENTS);
        assertThat(count("SELECT COUNT(*) FROM evidence_files")).isEqualTo(CLIENTS);
        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'PROCESS_REPORT'")).isEqualTo(CLIENTS);
        // Submission never claims the slot; only confirmation does.
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isZero();
    }

    @Test
    void exactlyOneOfFiftyConcurrentConfirmationsWins() throws Exception {
        publishDay(admin());
        List<Long> reportIds = new ArrayList<>();
        for (Account player : players()) {
            reportIds.add(submitMatchingSingles(player, guest("Guest " + player.id(), "GUEST-" + player.id()),
                    3, "10:00").reportId());
        }

        List<ConfirmationService.Result> results = runTogether(reportIds.stream()
                .<Callable<ConfirmationService.Result>>map(id -> () -> confirmations.confirm(id, null))
                .toList());

        assertThat(results).filteredOn(r -> r.outcome() == ConfirmationService.Outcome.CONFIRMED).hasSize(1);
        assertThat(results).filteredOn(r -> r.outcome() == ConfirmationService.Outcome.CONFLICT).hasSize(CLIENTS - 1);
        assertThat(count("SELECT COUNT(*) FROM reports")).as("reports stored").isEqualTo(CLIENTS);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFIRMED'")).as("confirmed reports").isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots WHERE court_number = 3 AND slot_time = '10:00'"))
                .as("confirmed occupied slot").isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFLICT'")).as("conflict reports")
                .isEqualTo(CLIENTS - 1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status NOT IN ('CONFIRMED', 'CONFLICT')"))
                .as("lost or undecided reports").isZero();
    }

    @Test
    void fiftyReportsForOneSlotThroughTheWorkerPoolLeaveExactlyOneBooking() throws Exception {
        publishDay(admin());
        List<Long> ids = runTogether(players().stream().<Callable<Long>>map(player -> () ->
                submitMatchingSingles(player, guest("Guest " + player.id(), "GUEST-" + player.id()), 3, "10:00")
                        .reportId()).toList());

        // The background workers read every photo and confirm in parallel, as on the server.
        drainJobs();

        assertThat(ids).hasSize(CLIENTS);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFIRMED'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM reports WHERE status = 'CONFLICT'")).isEqualTo(CLIENTS - 1);
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots WHERE court_number = 3 AND slot_time = '10:00'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'PROCESS_REPORT' AND status <> 'COMPLETED'")).isZero();
    }

    private List<Account> players() {
        List<Account> players = new ArrayList<>();
        for (int i = 1; i <= CLIENTS; i++) {
            players.add(player("Player " + i, String.format("RACE-%03d", i)));
        }
        return players;
    }
}
