package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.ApiException;

/** Fort Greene Park closes at 21:00 like its paper sheet (7a to 8p): the 20:00 session is the last one. */
class LastSessionTest extends PostgresIntegrationTest {

    @Test
    void theLastSessionOfTheDayCanBeReportedAndConfirmed() {
        publishDay(admin());
        setTime(LocalTime.of(20, 10));
        Account player = player("Night Player", "TEST-2001");

        ReportService.SubmitResult result = submitMatchingSingles(player, guest("Guest", "GUEST-2001"), 1, "20:00");
        drainJobs();

        assertThat(reportStatus(result.reportId())).isEqualTo("CONFIRMED");
        assertThat(venue().closingLabel()).isEqualTo("21:00");
    }

    @Test
    void noSessionStartsAfterTheLastRowOfTheSheet() {
        publishDay(admin());
        setTime(LocalTime.of(20, 30));
        Account player = player("Late Player", "TEST-2101");

        assertThatThrownBy(() -> submitMatchingSingles(player, guest("Guest", "GUEST-2101"), 1, "21:00"))
                .isInstanceOf(ApiException.class);
    }
}
