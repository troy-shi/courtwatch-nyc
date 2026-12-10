package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/** One-time on-site codes, issued only inside the venue area (reports no longer need one; see SheetCodeTest). */
class SiteCodeTest extends PostgresIntegrationTest {

    @Test
    void codesAreIssuedOnlyInsideTheVenueAreaAndAreHardToMisread() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        assertThatThrownBy(() -> reportService.issueSiteCode(avery, venue().id(), 1, LocalTime.of(9, 0), OUTSIDE_LAT,
                OUTSIDE_LON)).isInstanceOf(ApiException.class).hasMessageContaining("Fort Greene Park");
        ReportService.SiteCode code = siteCode(avery, 1, "09:00");
        assertThat(code.code()).matches("[ACDEFGHJKLMNPQRTUVWXY34679]{3}");
        assertThat(code.expiresAt()).isEqualTo(java.time.OffsetDateTime.now(clock).plusMinutes(10));
    }

    @Test
    void codeRequestsAreLimitedPerHour() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        for (int i = 0; i < 6; i++) {
            siteCode(avery, 1, "09:00");
        }
        assertThatThrownBy(() -> siteCode(avery, 1, "09:00")).isInstanceOf(RetryLaterException.class);
        setTime(LocalTime.of(9, 1));
        assertThat(siteCode(avery, 1, "10:00").code()).hasSize(3);
    }
}
