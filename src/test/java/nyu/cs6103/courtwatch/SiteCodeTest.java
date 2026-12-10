package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/** One-time on-site codes prove the photo was taken at the courts for this report. */
class SiteCodeTest extends PostgresIntegrationTest {

    private ReportService.SubmitCommand singles(Account reporter, int court, String time, Long codeId) {
        return new ReportService.SubmitCommand(venue().id(), court, LocalTime.parse(time), Report.PlayType.SINGLES, 1,
                INSIDE_LAT, INSIDE_LON, List.of(participant(reporter), guest("Guest", "GUEST-1")), codeId);
    }

    private byte[] photoWith(Account reporter, int court, String time, String code) {
        return SyntheticPhotos.entry(reporter.fullName(), reporter.permitNumber(), court, time, 0.95, code);
    }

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
    void theVenueAreaReaches150MetresFromTheCourts() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        assertThat(venue().radiusMeters()).isEqualTo(150);
        // About 120 m and 200 m north of the middle of the courts (40.690554, -73.975459).
        assertThat(reportService.issueSiteCode(avery, venue().id(), 1, LocalTime.of(9, 0), 40.691634, -73.975459))
                .isNotNull();
        assertThatThrownBy(() -> reportService.issueSiteCode(avery, venue().id(), 2, LocalTime.of(9, 0), 40.692354,
                -73.975459)).isInstanceOf(ApiException.class).hasMessageContaining("Fort Greene Park");
    }

    @Test
    void aReportNeedsItsOwnFreshCodeForThatCourtAndTime() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        assertThatThrownBy(() -> reportService.submit(avery, singles(avery, 1, "09:00", null),
                photo(photoWith(avery, 1, "09:00", "AAA")))).hasMessageContaining("on-site code");

        ReportService.SiteCode blairs = siteCode(blair, 1, "09:00");
        assertThatThrownBy(() -> reportService.submit(avery, singles(avery, 1, "09:00", blairs.id()),
                photo(photoWith(avery, 1, "09:00", blairs.code())))).hasMessageContaining("on-site code");

        ReportService.SiteCode court2 = siteCode(avery, 2, "09:00");
        assertThatThrownBy(() -> reportService.submit(avery, singles(avery, 1, "09:00", court2.id()),
                photo(photoWith(avery, 1, "09:00", court2.code())))).hasMessageContaining("another court or time");

        ReportService.SiteCode old = siteCode(avery, 1, "09:00");
        setTime(LocalTime.of(8, 11));
        assertThatThrownBy(() -> reportService.submit(avery, singles(avery, 1, "09:00", old.id()),
                photo(photoWith(avery, 1, "09:00", old.code())))).hasMessageContaining("expired");
        assertThat(count("SELECT COUNT(*) FROM reports")).isZero();
    }

    @Test
    void aLooselyWrittenNameStillMatchesButEveryDigitMustBeExact() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        ReportService.SiteCode first = siteCode(avery, 1, "09:00");
        long blurredName = reportService.submit(avery, singles(avery, 1, "09:00", first.id()),
                photo(SyntheticPhotos.entry("Morgan Lee + Avary Tesl", "TEST-1001", 1, "09:00", 0.95, first.code()))).reportId();
        ReportService.SiteCode second = siteCode(avery, 2, "10:00");
        long wrongDigit = reportService.submit(avery, singles(avery, 2, "10:00", second.id()),
                photo(SyntheticPhotos.entry("Avery Test", "TEST-1007", 2, "10:00", 0.95, second.code()))).reportId();
        ReportService.SiteCode third = siteCode(avery, 3, "11:00");
        long otherName = reportService.submit(avery, singles(avery, 3, "11:00", third.id()),
                photo(SyntheticPhotos.entry("Morgan Lee", "TEST-1001", 3, "11:00", 0.95, third.code()))).reportId();
        drainJobs();

        assertThat(reportStatus(blurredName)).isEqualTo("CONFIRMED");
        assertThat(reportStatus(wrongDigit)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.sql("SELECT rejection_reason FROM reports WHERE id = :id").param("id", wrongDigit)
                .query(String.class).single()).contains("permit number");
        assertThat(reportStatus(otherName)).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void aCodeWorksOnceAndMustAppearInThePhoto() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        ReportService.SiteCode code = siteCode(avery, 1, "09:00");
        // The photo shows a different code: everything else matches, but it goes to an administrator.
        String wrong = code.code().equals("AAA") ? "CCC" : "AAA";
        long reportId = reportService.submit(avery, singles(avery, 1, "09:00", code.id()),
                photo(photoWith(avery, 1, "09:00", wrong))).reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.sql("SELECT rejection_reason FROM reports WHERE id = :id").param("id", reportId)
                .query(String.class).single()).contains("on-site code");
        assertThatThrownBy(() -> reportService.submit(avery, singles(avery, 1, "09:00", code.id()),
                photo(photoWith(avery, 1, "09:00", code.code())))).hasMessageContaining("already used");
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
