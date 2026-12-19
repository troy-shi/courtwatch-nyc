package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.AccountAdminService;
import nyu.cs6103.courtwatch.admin.ReviewService;
import nyu.cs6103.courtwatch.admin.TranscriptionService;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.attendance.CheckInService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.ApiException;

@AutoConfigureMockMvc
class ModificationTest extends PostgresIntegrationTest {

    private static final String GRID = "/api/public/venues/fort-greene-park/schedules/2026-11-16";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionChangeService changes;
    @Autowired
    private ConfirmationService confirmations;
    @Autowired
    private ReviewService reviews;
    @Autowired
    private TranscriptionService transcriptions;
    @Autowired
    private CheckInService checkIns;
    @Autowired
    private AttendanceScheduler attendanceScheduler;
    @Autowired
    private AccountAdminService accountAdmin;
    @Autowired
    private PasswordEncoder passwords;

    private long confirmedReport(Account reporter, Account partner, int court, String time) {
        long reportId = submitMatchingSingles(reporter, participant(partner), court, time).reportId();
        assertThat(confirmations.confirm(reportId, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        return reportId;
    }

    private long sessionOf(long reportId) {
        return jdbc.sql("SELECT id FROM confirmed_sessions WHERE source_report_id = :id").param("id", reportId)
                .query(Long.class).single();
    }

    private String cellState(int court, String time) throws Exception {
        String body = mvc.perform(get(GRID)).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<List<String>>read(body,
                "$.cells[?(@.court == " + court + " && @.time == '" + time + "')].state").get(0);
    }

    @Test
    void playerCancelsBeforeStartAndTheSlotAndDayAreFreedForAReplacement() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        Account devon = player("Devon Mock", "TEST-1004");
        // Two reports for the same slot sent before either is confirmed: the second loses and is kept as a dispute.
        long first = submitMatchingSingles(avery, participant(blair), 3, "10:00").reportId();
        long second = submitMatchingSingles(devon, participant(blair), 3, "10:00").reportId();
        assertThat(confirmations.confirm(first, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        assertThat(confirmations.confirm(second, null).outcome()).isEqualTo(ConfirmationService.Outcome.CONFLICT);

        setTime(LocalTime.of(9, 30));
        SessionChangeService.ChangeResult result = changes.cancelByPlayer(first, avery.id(), "Rain");
        assertThat(result.change()).isEqualTo(SessionChangeService.Change.CANCELLED);
        assertThat(reportStatus(first)).isEqualTo("CANCELLED");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isZero();
        assertThat(count("SELECT COUNT(*) FROM session_participants WHERE released_at IS NULL")).isZero();
        // No active session holds the slot now; the disputed report is only counted, never shown as booked.
        assertThat(cellState(3, "10:00")).isEqualTo("UNKNOWN");

        // The administrator approves the disputed report instead; Blair's day is free again.
        assertThat(reviews.approve(second, admin.id()).outcome()).isEqualTo(ConfirmationService.Outcome.CONFIRMED);
        assertThat(cellState(3, "10:00")).isEqualTo("CONFIRMED");
        assertThat(count("SELECT COUNT(*) FROM audit_events WHERE event_type = 'SESSION_CANCELLED'")).isOne();
        assertThat(count("SELECT COUNT(*) FROM audit_events WHERE event_type = 'REPORT_RECONSIDERED'")).isOne();
    }

    @Test
    void cancellingIsOnlyForTheReporterBeforeTheStartAndNeedsAReason() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = confirmedReport(avery, blair, 1, "10:00");

        assertThatThrownBy(() -> changes.cancelByPlayer(reportId, blair.id(), "Rain"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> changes.cancelByPlayer(reportId, avery.id(), "  "))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("reason"));
        setTime(LocalTime.of(10, 0));
        assertThatThrownBy(() -> changes.cancelByPlayer(reportId, avery.id(), "Rain"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status().value()).isEqualTo(409));
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
    }

    @Test
    void withdrawnReportIsNotRevivedByBackgroundProcessing() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = submitMatchingSingles(avery, participant(blair), 2, "11:00").reportId();

        assertThat(changes.cancelByPlayer(reportId, avery.id(), null).change())
                .isEqualTo(SessionChangeService.Change.WITHDRAWN);
        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CANCELLED");
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions")).isZero();
    }

    @Test
    void reporterChangesPlayersOnlyWhileTheReportIsOpen() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        long reportId = submitMatchingSingles(avery, guest("Wrong Name", "GUEST-1"), 2, "12:00").reportId();
        String players = """
                {"players":[{"fullName":"Avery Test","permitNumber":"TEST-1001"},
                            {"fullName":"Right Name","permitNumber":"guest-2"}]}
                """;

        mvc.perform(put("/api/reports/" + reportId + "/participants").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON).content(players))
                .andExpect(status().isOk()).andExpect(jsonPath("$[1].permitNumber").value("GUEST-2"));
        // The reporter must stay in the list, and the count must match singles.
        mvc.perform(put("/api/reports/" + reportId + "/participants").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"players":[{"fullName":"Someone","permitNumber":"X-1"},{"fullName":"Other","permitNumber":"X-2"}]}
                        """)).andExpect(status().isBadRequest());

        drainJobs();
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        mvc.perform(put("/api/reports/" + reportId + "/participants").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON).content(players)).andExpect(status().isConflict());
        assertThat(jdbc.sql("SELECT display_label FROM session_participants WHERE position_number = 2")
                .query(String.class).single()).isEqualTo("Right Name");
    }

    @Test
    void administratorRevokesAfterTheSessionAndOpenWarningsAreDismissed() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = confirmedReport(avery, blair, 4, "10:00");
        long sessionId = sessionOf(reportId);
        setTime(LocalTime.of(10, 20));
        checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON);
        setTime(LocalTime.of(11, 5));
        attendanceScheduler.enqueueDueEvaluations();
        drainJobs();
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE status = 'PENDING'")).isOne();

        changes.revoke(sessionId, admin.id(), "Sheet photo shows another name.");
        assertThat(reportStatus(reportId)).isEqualTo("REVOKED");
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE status = 'DISMISSED'")).isOne();
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isZero();
        assertThatThrownBy(() -> changes.revoke(sessionId, admin.id(), null)).isInstanceOf(ApiException.class);
    }

    @Test
    void anAdministratorRevokesABookingAndWarnsItsReporterInOneStep() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = confirmedReport(avery, blair, 4, "10:00");

        changes.revoke(sessionOf(reportId), admin.id(), "The sheet shows another name.", true);

        assertThat(reportStatus(reportId)).isEqualTo("REVOKED");
        assertThat(count("SELECT COUNT(*) FROM confirmed_slots")).isZero();
        // Decided already: it counts toward a pause, and only the reporter is warned, not the partner.
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + avery.id()
                + " AND warning_type = 'SHEET_MISMATCH' AND comment = 'The sheet shows another name.'"
                + " AND status = 'CONFIRMED' AND decided_by = " + admin.id()))
                .isOne();
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + blair.id())).isZero();
    }

    @Test
    void revokedSessionGetsNoCheckInsAndNoAttendanceWarnings() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long sessionId = sessionOf(confirmedReport(avery, blair, 5, "10:00"));

        changes.revoke(sessionId, admin.id(), null);
        setTime(LocalTime.of(10, 30));
        assertThatThrownBy(() -> checkIns.checkIn(avery.id(), sessionId, INSIDE_LAT, INSIDE_LON))
                .isInstanceOf(ApiException.class);
        setTime(LocalTime.of(11, 30));
        assertThat(attendanceScheduler.enqueueDueEvaluations()).isZero();
        assertThat(count("SELECT COUNT(*) FROM warnings")).isZero();
    }

    @Test
    void simultaneousCancellationsEndTheSessionExactlyOnce() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = confirmedReport(avery, blair, 6, "15:00");

        List<Boolean> results = runTogether(10, () -> {
            try {
                changes.cancelByPlayer(reportId, avery.id(), "Rain");
                return true;
            } catch (ApiException exception) {
                return false;
            }
        });

        assertThat(results).containsOnlyOnce(true);
        assertThat(count("SELECT COUNT(*) FROM audit_events WHERE event_type = 'SESSION_CANCELLED'")).isOne();
        assertThat(count("SELECT COUNT(*) FROM confirmed_sessions WHERE status = 'CANCELLED'")).isOne();
    }

    @Test
    void administratorCanClearAnEarlierBlankObservation() throws Exception {
        Account admin = admin();
        publishDay(admin);
        transcriptions.transcribe(venue(), DAY, List.of(new TranscriptionService.Entry(2, "14:00",
                TranscriptionService.RowState.BLANK, null)), admin.id());
        assertThat(cellState(2, "14:00")).isEqualTo("OBSERVED_BLANK");

        setTime(LocalTime.of(8, 5));
        transcriptions.transcribe(venue(), DAY, List.of(new TranscriptionService.Entry(2, "14:00",
                TranscriptionService.RowState.CLEAR, null)), admin.id());
        assertThat(cellState(2, "14:00")).isEqualTo("UNKNOWN");
    }

    @Test
    void administratorSessionsCanBeScopedToOneVenueAndDate() throws Exception {
        Account admin = admin();
        publishDay(admin);
        long otherId = jdbc.sql("""
                INSERT INTO venues (slug, name, address, latitude, longitude, radius_meters, court_count, opens_at, closes_at)
                SELECT 'other-court', 'Other Court', address, latitude, longitude, radius_meters, court_count, opens_at, closes_at
                FROM venues WHERE id = :id RETURNING id
                """).param("id", venue().id()).query(Long.class).single();
        var other = venues.requireSlug("other-court");
        schedules.publish(otherId, DAY, admin.id());
        var row = new TranscriptionService.Entry(2, "14:00", TranscriptionService.RowState.BOOKED, "SINGLES");
        transcriptions.transcribe(venue(), DAY, List.of(row), admin.id());
        transcriptions.transcribe(other, DAY, List.of(row), admin.id());

        mvc.perform(get("/api/admin/sessions").param("date", DAY.toString()).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/admin/sessions").param("date", DAY.toString()).param("venueId", String.valueOf(venue().id()))
                .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].venueName").value(venue().name()));
        mvc.perform(get("/api/admin/sessions").param("date", DAY.toString()).param("venueId", String.valueOf(otherId))
                .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].venueName").value("Other Court"));
        mvc.perform(get("/api/admin/sessions").param("date", DAY.plusDays(1).toString()).param("venueId", String.valueOf(otherId))
                .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/admin/sessions").param("date", DAY.toString()).param("venueId", String.valueOf(otherId))
                .with(user("player").roles("PLAYER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledPlayerCannotSignInOrUseTheApi() throws Exception {
        Account admin = admin();
        Account avery = accounts.findById(accounts.insert("Avery Test", "TEST-1001", "avery@courtwatch.test",
                passwords.encode("long-enough-1"), Account.Role.PLAYER)).orElseThrow();

        accountAdmin.setStatus(avery.id(), Account.Status.DISABLED, admin.id());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "long-enough-1")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/reports/mine").with(user(avery.email()))).andExpect(status().isUnauthorized());

        accountAdmin.setStatus(avery.id(), Account.Status.ACTIVE, admin.id());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "long-enough-1")).andExpect(status().isOk());
        // No self-lockout and no disabling other administrators.
        assertThatThrownBy(() -> accountAdmin.setStatus(admin.id(), Account.Status.DISABLED, admin.id()))
                .isInstanceOf(ApiException.class);
        mvc.perform(get("/api/admin/audit").with(user(admin.email()).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].eventType").value("ACCOUNT_ENABLED"));
    }

    @Test
    void userChangesPasswordAndVerifiedEmail() throws Exception {
        Account avery = accounts.findById(accounts.insert("Avery Test", "TEST-1001", "avery@courtwatch.test",
                passwords.encode("long-enough-1"), Account.Role.PLAYER)).orElseThrow();

        mvc.perform(post("/api/account/password").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"wrong-password\",\"newPassword\":\"new-password-2\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/account/password").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"long-enough-1\",\"newPassword\":\"new-password-2\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/account/email/code").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"avery.new@courtwatch.test\"}"))
                .andExpect(status().isOk());
        String code = mailer.codeFor("avery.new@courtwatch.test");
        mvc.perform(post("/api/account/email").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"avery.new@courtwatch.test\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk());

        Account updated = accounts.findById(avery.id()).orElseThrow();
        assertThat(updated.email()).isEqualTo("avery.new@courtwatch.test");
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery.new@courtwatch.test")
                .param("password", "new-password-2")).andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "new-password-2")).andExpect(status().isUnauthorized());
    }
}
