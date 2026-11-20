package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;

/** Several venues, flexible doubles, and the public profile. */
@AutoConfigureMockMvc
class VenueAndProfileTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;

    private static final String NEW_VENUE = """
            {"slug":"test-park","name":"Test Park","address":"1 Test Ave","description":"Two courts.",
             "latitude":40.7000,"longitude":-73.9000,"radiusMeters":200,"courtCount":2,"opens":"08:00","closes":"12:00",
             "coverImage":null}
            """;

    @Test
    void administratorAddsAVenueWithItsOwnCourtsHoursAndArea() throws Exception {
        Account admin = admin();
        mvc.perform(post("/api/admin/venues").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(NEW_VENUE))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.courtCount").value(2));
        mvc.perform(post("/api/admin/venues").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(NEW_VENUE)).andExpect(status().isConflict());
        long venueId = venues.requireSlug("test-park").id();
        schedules.publish(venueId, DAY, admin.id());

        mvc.perform(get("/api/public/venues").param("date", DAY.toString()))
                .andExpect(jsonPath("$[1].venue.slug").value("test-park"))
                .andExpect(jsonPath("$[1].published").value(true))
                .andExpect(jsonPath("$[1].hours.length()").value(4));
        mvc.perform(get("/api/public/venues/test-park/schedules/" + DAY))
                .andExpect(jsonPath("$.courts.length()").value(2))
                .andExpect(jsonPath("$.hours[0]").value("08:00"));

        Account avery = player("Avery Test", "TEST-1001");
        // Court 3 does not exist there, and Fort Greene's location is outside its area.
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venueId, 3, LocalTime.of(9, 0),
                Report.PlayType.SINGLES, 1, 40.7, -73.9, List.of(participant(avery), guest("G", "GUEST-1")), null),
                photo(SyntheticPhotos.plainPng("x")))).isInstanceOf(ApiException.class).hasMessageContaining("between 1 and 2");
        ReportService.SubmitResult outside = reportService.submit(avery, new ReportService.SubmitCommand(venueId, 2,
                LocalTime.of(9, 0), Report.PlayType.SINGLES, 1, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G", "GUEST-1")),
                reportService.issueSiteCode(avery, venueId, 2, LocalTime.of(9, 0), 40.7, -73.9).id()),
                photo(SyntheticPhotos.plainPng("x")));
        assertThat(outside.status()).isEqualTo(Report.Status.REJECTED);
        assertThat(outside.reason()).contains("Test Park");
    }

    @Test
    void doublesTakeFourToEightPlayersForOneOrTwoHours() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        List<Report.Participant> six = List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"),
                guest("G4", "GUEST-4"), guest("G5", "GUEST-5"), guest("G6", "GUEST-6"));
        ReportService.SiteCode code = siteCode(avery, 3, "10:00");
        long reportId = reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 3, LocalTime.of(10, 0),
                Report.PlayType.DOUBLES, 1, INSIDE_LAT, INSIDE_LON, six, code.id()),
                photo(SyntheticPhotos.entry("Avery Test", "TEST-1001", 3, "10:00", 0.95, code.code()))).reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM session_participants")).isEqualTo(6);

        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 4,
                LocalTime.of(12, 0), Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3")), null),
                photo(SyntheticPhotos.plainPng("x")))).hasMessageContaining("4 to 8");
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 4,
                LocalTime.of(12, 0), Report.PlayType.SINGLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2")), null), photo(SyntheticPhotos.plainPng("x"))))
                .hasMessageContaining("one hour");
    }

    @Test
    void avatarIsReencodedAsASmallSquareAndServedPublicly() throws Exception {
        Account avery = player("Avery Test", "TEST-1001");
        MockMultipartFile picture = new MockMultipartFile("avatar", "me.png", "image/png", SyntheticPhotos.plainPng("me"));
        String body = mvc.perform(multipart("/api/account/avatar").file(picture).with(csrf()).with(user(avery.email())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String name = com.jayway.jsonpath.JsonPath.read(body, "$.avatarName");
        mvc.perform(get("/api/public/avatars/" + name))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        MockMultipartFile fake = new MockMultipartFile("avatar", "me.png", "image/png", "<svg/>".getBytes());
        mvc.perform(multipart("/api/account/avatar").file(fake).with(csrf()).with(user(avery.email())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void qrCodesEncodeOnlyPagesOfThisSite() throws Exception {
        mvc.perform(get("/api/public/qr.svg").param("path", "/report.html?v=fort-greene-park"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
        mvc.perform(get("/api/public/qr.svg").param("path", "https://example.org/")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/public/qr.svg").param("path", "//example.org/")).andExpect(status().isBadRequest());
    }
}
