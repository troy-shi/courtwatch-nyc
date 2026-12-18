package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.TranscriptionService;
import nyu.cs6103.courtwatch.admin.TranscriptionService.Entry;
import nyu.cs6103.courtwatch.admin.TranscriptionService.RowState;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SavedAddressAnswers;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/** Several venues, flexible doubles, and the public profile. */
@AutoConfigureMockMvc
class VenueAndProfileTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ScheduleRepository scheduleRows;
    @Autowired
    private TranscriptionService transcriptions;
    @Autowired
    private SavedAddressAnswers addresses;

    private static final String NEW_VENUE = """
            {"slug":"test-park","name":"Test Park","address":"1 Test Ave","description":"Two courts.",
             "latitude":40.7000,"longitude":-73.9000,"radiusMeters":200,"courtCount":2,"opens":"08:00","closes":"12:00",
             "coverImage":null}
            """;

    /** Two courts, 08:00–12:00, a 200 m area: what NEW_VENUE describes. */
    private long insertTestPark() {
        return venues.insert(new VenueRepository.VenueInput("test-park", "Test Park", "1 Test Ave", "Two courts.", 40.7, -73.9,
                200, 2, LocalTime.of(8, 0), LocalTime.of(12, 0), null));
    }

    @Test
    void aVenueHasItsOwnCourtsHoursAndArea() throws Exception {
        Account admin = admin();
        long venueId = insertTestPark();
        assertThatThrownBy(this::insertTestPark).isInstanceOf(ConflictException.class);
        schedules.publish(venueId, DAY, admin.id());

        mvc.perform(get("/api/public/venues"))
                .andExpect(jsonPath("$[1].venue.slug").value("test-park"))
                .andExpect(jsonPath("$[1].published").value(true))
                .andExpect(jsonPath("$[1].hours.length()").value(4));
        mvc.perform(get("/api/public/venues/test-park/schedules/" + DAY))
                .andExpect(jsonPath("$.courts.length()").value(2))
                .andExpect(jsonPath("$.hours[0]").value("08:00"));

        Account avery = player("Avery Test", "TEST-1001");
        // Court 3 does not exist there, and Fort Greene's location is outside its area.
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venueId, 3, LocalTime.of(9, 0),
                Report.PlayType.SINGLES, 1, 40.7, -73.9, List.of(participant(avery), guest("G", "GUEST-1"))),
                photo(SyntheticPhotos.plainPng("x")))).isInstanceOf(ApiException.class).hasMessageContaining("between 1 and 2");
        ReportService.SubmitResult outside = reportService.submit(avery, new ReportService.SubmitCommand(venueId, 2,
                LocalTime.of(9, 0), Report.PlayType.SINGLES, 1, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G", "GUEST-1"))), photo(SyntheticPhotos.plainPng("x")));
        assertThat(outside.status()).isEqualTo(Report.Status.REJECTED);
        assertThat(outside.reason()).contains("Test Park");
    }

    /** What the map service replies for a house-number match and for a match on the street only. */
    private static final String HOUSE_MATCH = """
            [{"lat":"40.693012","lon":"-73.987104","display_name":"100, Example Street, Brooklyn, New York, 11201, United States",
              "address":{"house_number":"100","road":"Example Street","postcode":"11201"}}]
            """;
    private static final String STREET_MATCH = """
            [{"lat":"40.693500","lon":"-73.986000","display_name":"Example Street, Brooklyn, New York, 11201, United States",
              "address":{"road":"Example Street","postcode":"11201"}}]
            """;

    private static String testCourt(String street, String zip, String name) {
        return testCourt(street, zip, name, null);
    }

    private static String testCourt(String street, String zip, String name, String cover) {
        return "{\"street\":\"" + street + "\",\"unit\":\"\",\"city\":\"Brooklyn\",\"state\":\"NY\",\"zip\":\"" + zip
                + "\",\"name\":\"" + name + "\",\"coverImage\":" + (cover == null ? "null" : "\"" + cover + "\"") + "}";
    }

    @Test
    void administratorAddsATestCourtFromAMailingAddressOnly() throws Exception {
        Account admin = admin();
        addresses.answer("100 Example St, Brooklyn, NY 11201", HOUSE_MATCH);

        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(testCourt("100 Example St", "11201", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.venue.name").value("100 Example St"))
                .andExpect(jsonPath("$.venue.slug").value("100-example-st"))
                .andExpect(jsonPath("$.venue.address").value("100 Example St, Brooklyn, NY 11201"))
                .andExpect(jsonPath("$.venue.latitude").value(40.693012))
                .andExpect(jsonPath("$.venue.longitude").value(-73.987104))
                .andExpect(jsonPath("$.venue.radiusMeters").value(150))
                .andExpect(jsonPath("$.venue.courtCount").value(6))
                .andExpect(jsonPath("$.foundAddress").value("100, Example Street, Brooklyn, New York, 11201, United States"));
        // Today's sheet is published at once, so reports and check-ins can be tried right away.
        long id = venues.requireSlug("100-example-st").id();
        assertThat(scheduleRows.findByDate(id, DAY)).isPresent();

        // A name typed in the form is used instead of the street, and an uploaded cover picture is kept.
        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(testCourt("100 Example St", "11201", "Office Court", "/api/public/covers/office.jpg")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.venue.name").value("Office Court"))
                .andExpect(jsonPath("$.venue.slug").value("office-court"))
                .andExpect(jsonPath("$.venue.coverImage").value("/api/public/covers/office.jpg"));
        // Only pictures stored by this site are accepted as covers.
        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(testCourt("100 Example St", "11201", "Elsewhere", "https://example.com/a.jpg")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.coverImage").exists());
    }

    @Test
    void anAddressThatIsNotAnExactMailingAddressAddsNothing() throws Exception {
        Account admin = admin();
        int before = venues.findAll().size();
        addresses.answer("100 Example St, Brooklyn, NY 11201", STREET_MATCH);
        addresses.answer("100 Example St, Brooklyn, NY 11205", HOUSE_MATCH);

        // Only the street is known, not the house; a match in another ZIP code is not this address.
        for (String zip : List.of("11201", "11205")) {
            mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                    .contentType(MediaType.APPLICATION_JSON).content(testCourt("100 Example St", zip, "")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("exact address")));
        }
        // A 4-digit ZIP or a street without a house number is refused before asking the map service.
        int asked = addresses.asked().size();
        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(testCourt("100 Example St", "1120", "")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.zip").exists());
        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(testCourt("Example St", "11201", "")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.street").exists());
        assertThat(addresses.asked()).hasSize(asked);

        addresses.down(true);
        try {
            mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(admin.email()).roles("ADMIN"))
                    .contentType(MediaType.APPLICATION_JSON).content(testCourt("100 Example St", "11201", "")))
                    .andExpect(status().isServiceUnavailable());
        } finally {
            addresses.down(false);
        }
        mvc.perform(post("/api/admin/venues/from-address").with(csrf()).with(user(player("Avery Test", "TEST-1001").email()))
                .contentType(MediaType.APPLICATION_JSON).content(testCourt("100 Example St", "11201", "")))
                .andExpect(status().isForbidden());
        assertThat(venues.findAll()).hasSize(before);
    }

    @Test
    void doublesTakeFourToEightPlayersForOneOrTwoHours() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        List<Report.Participant> six = List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"),
                guest("G4", "GUEST-4"), guest("G5", "GUEST-5"), guest("G6", "GUEST-6"));
        long reportId = reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 3, LocalTime.of(10, 0),
                Report.PlayType.DOUBLES, 1, INSIDE_LAT, INSIDE_LON, six), photo(sheetPhoto(DAY))).reportId();
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM session_participants")).isEqualTo(6);

        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 4,
                LocalTime.of(12, 0), Report.PlayType.DOUBLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2"), guest("G3", "GUEST-3"))),
                photo(SyntheticPhotos.plainPng("x")))).hasMessageContaining("4 to 8");
        assertThatThrownBy(() -> reportService.submit(avery, new ReportService.SubmitCommand(venue().id(), 4,
                LocalTime.of(12, 0), Report.PlayType.SINGLES, 2, INSIDE_LAT, INSIDE_LON,
                List.of(participant(avery), guest("G2", "GUEST-2"))), photo(SyntheticPhotos.plainPng("x"))))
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
    void anUploadedCoverPictureIsReencodedServedPubliclyAndSavedWithTheVenue() throws Exception {
        Account admin = admin();
        MockMultipartFile picture = new MockMultipartFile("cover", "park.png", "image/png", SyntheticPhotos.plainPng("park"));
        String body = mvc.perform(multipart("/api/admin/venues/covers").file(picture).with(csrf())
                .with(user(admin.email()).roles("ADMIN"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String cover = com.jayway.jsonpath.JsonPath.read(body, "$.coverImage");
        assertThat(cover).startsWith("/api/public/covers/").endsWith(".jpg");
        mvc.perform(get(cover)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG));

        long venueId = insertTestPark();
        mvc.perform(put("/api/admin/venues/" + venueId).with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(NEW_VENUE.replace("\"coverImage\":null", "\"coverImage\":\"" + cover + "\"")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.coverImage").value(cover));
        // Players cannot upload, and an outside address is refused as a cover.
        mvc.perform(multipart("/api/admin/venues/covers").file(picture).with(csrf()).with(user(player("Avery Test", "TEST-1001").email())))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/venues/" + venueId).with(csrf()).with(user(admin.email()).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(NEW_VENUE.replace("\"coverImage\":null", "\"coverImage\":\"https://example.com/x.jpg\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aHiddenCourtLeavesTheListTakesNoReportsAndKeepsItsHistory() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        long reportId = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 2, "10:00").reportId();
        drainJobs();
        long venueId = venue().id();
        String slug = venue().slug();

        mvc.perform(post("/api/admin/venues/" + venueId + "/hide").with(csrf()).with(user(admin.email()).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(true));
        mvc.perform(get("/api/public/venues")).andExpect(jsonPath("$[?(@.venue.slug == '" + slug + "')]").isEmpty());
        mvc.perform(get("/api/public/venues/" + slug)).andExpect(status().isNotFound());
        assertThatThrownBy(() -> schedules.publish(venueId, DAY.plusDays(1), admin.id())).isInstanceOf(ApiException.class);
        // Nothing was deleted: the booking and the sheet are still there.
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        assertThat(scheduleRows.findByDate(venueId, DAY)).isPresent();

        mvc.perform(post("/api/admin/venues/" + venueId + "/show").with(csrf()).with(user(admin.email()).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(false));
        mvc.perform(get("/api/public/venues/" + slug)).andExpect(status().isOk());
    }

    @Test
    void qrCodesEncodeOnlyPagesOfThisSite() throws Exception {
        mvc.perform(get("/api/public/qr.svg").param("path", "/report.html?v=fort-greene-park"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
        mvc.perform(get("/api/public/qr.svg").param("path", "https://example.org/")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/public/qr.svg").param("path", "//example.org/")).andExpect(status().isBadRequest());
    }

    @Test
    void usuallyBusyAveragesConfirmedHoursOnTheSameWeekdayOfFinishedDays() throws Exception {
        Account admin = admin();
        // DAY is a Monday. The two earlier Mondays count; a Sunday and today's own sheet do not.
        bookPastSheet(admin, DAY.minusWeeks(1), new Entry(1, "18:00", RowState.BOOKED, "SINGLES"),
                new Entry(2, "18:00", RowState.BOOKED, "SINGLES"));
        bookPastSheet(admin, DAY.minusWeeks(2), new Entry(1, "18:00", RowState.BOOKED, "SINGLES"),
                new Entry(3, "09:00", RowState.BOOKED, "DOUBLES", 2));
        bookPastSheet(admin, DAY.minusDays(1), new Entry(4, "18:00", RowState.BOOKED, "SINGLES"));
        publishDay(admin);
        transcriptions.transcribe(venue(), DAY, List.of(new Entry(5, "18:00", RowState.BOOKED, "SINGLES")), admin.id());

        // Today looks back at the two finished Mondays.
        mvc.perform(get("/api/public/venues/fort-greene-park/busy/" + DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekday").value("MONDAY"))
                .andExpect(jsonPath("$.sheets").value(2))
                .andExpect(jsonPath("$.courtCount").value(6))
                .andExpect(jsonPath("$.hours[0].time").value("07:00"))
                .andExpect(jsonPath("$.hours[0].averageBooked").value(0.0))
                .andExpect(jsonPath("$.hours[2].averageBooked").value(0.5))
                .andExpect(jsonPath("$.hours[3].averageBooked").value(0.5))
                .andExpect(jsonPath("$.hours[11].time").value("18:00"))
                .andExpect(jsonPath("$.hours[11].averageBooked").value(1.5));
    }

    @Test
    void publicPagesShowOnlyTodaysSheet() throws Exception {
        publishDay(admin());
        for (String path : List.of("/schedules/" + DAY.plusDays(1), "/schedules/" + DAY.minusDays(1),
                "/busy/" + DAY.plusWeeks(1), "/schedules/" + DAY.plusDays(1) + "/slots/1/18:00")) {
            mvc.perform(get("/api/public/venues/fort-greene-park" + path)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Only today's sheet is shown: these courts are booked on the day, at the courts."));
        }
        mvc.perform(get("/api/public/schedules/" + DAY.plusDays(1) + "/stream")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/public/venues/fort-greene-park/schedules/" + DAY)).andExpect(status().isOk());
    }

    /** Past dates cannot be published through the service, so the sheet row is inserted as it would have been that day. */
    private void bookPastSheet(Account admin, LocalDate date, Entry... entries) {
        scheduleRows.insert(venue().id(), date, admin.id(), OffsetDateTime.now(clock).minusDays(30)).orElseThrow();
        transcriptions.transcribe(venue(), date, List.of(entries), admin.id());
    }
}
