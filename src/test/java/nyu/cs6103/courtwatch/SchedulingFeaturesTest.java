package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.warning.WarningService;

/** Registration sign-in, slot details, calendar export, notifications, request ids, and sign-in throttling. */
@AutoConfigureMockMvc
class SchedulingFeaturesTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ConfirmationService confirmations;
    @Autowired
    private SessionChangeService changes;
    @Autowired
    private AttendanceScheduler attendanceScheduler;
    @Autowired
    private WarningService warnings;
    @Autowired
    private PasswordEncoder passwords;

    private long confirmedSession(Account reporter, Account partner, int court, String time) {
        long reportId = submitMatchingSingles(reporter, participant(partner), court, time).reportId();
        return confirmations.confirm(reportId, null).sessionId();
    }

    @Test
    void registrationSignsTheNewUserIn() throws Exception {
        mvc.perform(post("/api/auth/verification-code").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"new.player@courtwatch.test\"}")).andExpect(status().isOk());
        String code = mailer.codeFor("new.player@courtwatch.test");

        MockHttpSession session = (MockHttpSession) mvc.perform(post("/api/auth/register").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName":"New Player","permitNumber":"NYC-31337","email":"new.player@courtwatch.test","password":"long-enough-1","verificationCode":"%s"}
                        """.formatted(code)))
                .andExpect(status().isCreated())
                .andReturn().getRequest().getSession(false);

        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.permitNumber").value("NYC-31337"));
    }

    @Test
    void everyoneSeesDisplayNamesButOnlySignedInPlayersSeeSheetNamesAndNobodySeesPermits() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        Account casey = player("Casey Demo", "TEST-1003");
        accounts.updateProfile(avery.id(), "AceAvery", "");
        confirmedSession(avery, blair, 2, "10:00");
        String slot = "/api/public/venues/fort-greene-park/schedules/2026-11-16/slots/2/";

        mvc.perform(get(slot + "10:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signedIn").value(false))
                .andExpect(jsonPath("$.players[0].displayName").value("AceAvery"))
                .andExpect(jsonPath("$.players[1].displayName").value("Player"))
                .andExpect(jsonPath("$.players[0].fullName").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Avery Test"))));
        mvc.perform(get(slot + "10:00").with(user(casey.email())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booked").value(true))
                .andExpect(jsonPath("$.players[0].fullName").value("Avery Test"))
                .andExpect(jsonPath("$.players[1].fullName").value("Blair Sample"))
                .andExpect(jsonPath("$.youArePlaying").value(false))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("TEST-100"))));
        mvc.perform(get(slot + "11:00").with(user(casey.email())))
                .andExpect(jsonPath("$.booked").value(false));
    }

    @Test
    void playersExportTheirOwnSessionToACalendar() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        Account casey = player("Casey Demo", "TEST-1003");
        long sessionId = confirmedSession(avery, blair, 3, "14:00");

        String ics = mvc.perform(get("/api/sessions/" + sessionId + "/calendar.ics").with(user(blair.email())))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/calendar")))
                .andReturn().getResponse().getContentAsString();
        // 14:00 in New York on 2026-11-16 is 19:00 UTC (standard time).
        assertThat(ics).contains("BEGIN:VEVENT", "DTSTART:20261116T190000Z", "DTEND:20261116T200000Z", "\r\n");
        mvc.perform(get("/api/sessions/" + sessionId + "/calendar.ics").with(user(casey.email())))
                .andExpect(status().isNotFound());
    }

    @Test
    void playersAreEmailedAboutConfirmationCancellationAndWarningDecisions() {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long reportId = submitMatchingSingles(avery, participant(blair), 4, "16:00").reportId();
        confirmations.confirm(reportId, null);
        drainJobs();
        assertThat(mailer.messages()).extracting(m -> m.to() + " " + m.subject()).containsExactly(
                "test-1001@courtwatch.test CourtWatch NYC: booking confirmed",
                "test-1002@courtwatch.test CourtWatch NYC: booking confirmed");

        mailer.reset();
        changes.cancelByPlayer(reportId, avery.id(), "Rain");
        drainJobs();
        assertThat(mailer.messages()).hasSize(2)
                .allMatch(m -> m.subject().endsWith("booking cancelled") && m.text().contains("Reason: Rain"));

        // A missed check-in warning, then the administrator's decision is emailed to that player.
        mailer.reset();
        long sessionId = confirmedSession(avery, blair, 5, "10:00");
        setTime(LocalTime.of(11, 5));
        attendanceScheduler.enqueueDueEvaluations();
        drainJobs();
        long warningId = jdbc.sql("SELECT id FROM warnings WHERE account_id = :id AND session_id = :s")
                .param("id", blair.id()).param("s", sessionId).query(Long.class).single();
        mailer.reset();
        warnings.decide(warningId, admin.id(), WarningService.Decision.DISMISS);
        drainJobs();
        assertThat(mailer.messages()).singleElement().satisfies(m -> {
            assertThat(m.to()).isEqualTo(blair.email());
            assertThat(m.text()).contains("missed check in", "dismissed");
        });
    }

    @Test
    void everyResponseCarriesARequestId() throws Exception {
        mvc.perform(get("/api/public/config").header("X-Request-Id", "abc12345-test"))
                .andExpect(header().string("X-Request-Id", "abc12345-test"));
        // Ids that are not plain letters, digits, and dashes are replaced, so they cannot pollute the log.
        String replaced = mvc.perform(get("/api/public/config").header("X-Request-Id", "bad id\nINFO forged"))
                .andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(replaced).matches("[0-9a-f-]{36}");
    }

    @Test
    void repeatedWrongPasswordsAreThrottled() throws Exception {
        accounts.insert("Throttle Test", "TEST-9001", "throttle@courtwatch.test", passwords.encode("long-enough-1"),
                Account.Role.PLAYER);
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).param("email", "throttle@courtwatch.test")
                    .param("password", "wrong-password")).andExpect(status().isUnauthorized());
        }
        // Even the right password waits until the window has passed.
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "throttle@courtwatch.test")
                .param("password", "long-enough-1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        setTime(LocalTime.of(8, 16));
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "throttle@courtwatch.test")
                .param("password", "long-enough-1")).andExpect(status().isOk());
    }
}
