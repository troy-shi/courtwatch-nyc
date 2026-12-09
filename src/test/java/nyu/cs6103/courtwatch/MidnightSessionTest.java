package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;

/** Fort Greene Park is open until midnight, so the 23:00–24:00 session must work end to end. */
class MidnightSessionTest extends PostgresIntegrationTest {

    @Test
    void theLastSessionOfTheDayCanBeReportedAndConfirmed() {
        publishDay(admin());
        setTime(LocalTime.of(23, 10));
        Account player = player("Night Player", "TEST-2301");

        ReportService.SubmitResult result = submitMatchingSingles(player, guest("Guest", "GUEST-2301"), 1, "23:00");
        drainJobs();

        assertThat(reportStatus(result.reportId())).isEqualTo("CONFIRMED");
    }
}
