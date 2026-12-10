package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalTime;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.schedule.DailySheetCode;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;

/** A report is sent from inside the venue area with a photo of the day's sheet, recognized by its printed QR code. */
class SheetCodeTest extends PostgresIntegrationTest {

    @Test
    void eachVenueAndDayHasItsOwnCodeThatOpensTheReportPage() {
        String link = sheetCodes.link("https://courtwatch.test/", "fort-greene-park", DAY);
        assertThat(link).startsWith("https://courtwatch.test/report.html?v=fort-greene-park&d=2026-11-16&t=");
        assertThat(sheetCodes.token("fort-greene-park", DAY)).hasSize(16)
                .isEqualTo(sheetCodes.token("fort-greene-park", DAY))
                .isNotEqualTo(sheetCodes.token("fort-greene-park", DAY.plusDays(1)))
                .isNotEqualTo(sheetCodes.token("6-metrotech-center", DAY));

        assertThat(sheetCodes.problem(link, venue(), DAY)).isNull();
        assertThat(sheetCodes.problem(link, venue(), DAY.plusDays(1))).contains("sheet for 2026-11-16");
        assertThat(sheetCodes.problem(sheetCodes.link("https://x", "6-metrotech-center", DAY), venue(), DAY))
                .contains("another venue's sheet");
        assertThat(sheetCodes.problem("hello", venue(), DAY)).contains("not from a CourtWatch sheet");
    }

    @Test
    void theCodeIsReadFromAPhotoOfTheSheet() throws IOException {
        String link = sheetCodes.link("https://courtwatch.test", "fort-greene-park", DAY);
        assertThat(DailySheetCode.read(ImageIO.read(new ByteArrayInputStream(SyntheticPhotos.sheet(link))))).contains(link);
        assertThat(DailySheetCode.read(ImageIO.read(new ByteArrayInputStream(SyntheticPhotos.unreadable())))).isEmpty();
    }

    @Test
    void reportsAreAcceptedUpTo150MetresFromTheCourts() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        assertThat(venue().radiusMeters()).isEqualTo(150);
        // About 120 m and 200 m north of the middle of the courts (40.690554, -73.975459).
        ReportService.SubmitResult near = submitAt(avery, 1, 40.691634);
        ReportService.SubmitResult far = submitAt(blair, 2, 40.692354);
        drainJobs();

        assertThat(reportStatus(near.reportId())).isEqualTo("CONFIRMED");
        assertThat(far.status()).isEqualTo(Report.Status.REJECTED);
        assertThat(far.reason()).isEqualTo("You need to be at Fort Greene Park to send a report.");
    }

    private ReportService.SubmitResult submitAt(Account reporter, int court, double latitude) {
        return reportService.submit(reporter, new ReportService.SubmitCommand(venue().id(), court, LocalTime.of(9, 0),
                Report.PlayType.SINGLES, 1, latitude, -73.975459, List.of(participant(reporter), guest("Guest", "GUEST-" + court))),
                photo(sheetPhoto(DAY)));
    }
}
