package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.support.SyntheticPhotos;

@AutoConfigureMockMvc
class WebApiTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private PasswordEncoder passwords;

    private String requestCode(String email) throws Exception {
        mvc.perform(post("/api/auth/verification-code").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}")).andExpect(status().isOk());
        return mailer.codeFor(email);
    }

    private static String registration(String name, String permit, String email, String code) {
        return """
                {"fullName":"%s","permitNumber":"%s","email":"%s","password":"long-enough-1","verificationCode":"%s"}
                """.formatted(name, permit, email, code);
    }

    @Test
    void configGivesTodayAndTheTimeFromTheServerClock() throws Exception {
        // The base test freezes the clock at 08:00 on DAY.
        mvc.perform(get("/api/public/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today").value(DAY.toString()))
                .andExpect(jsonPath("$.now").value("08:00"));
    }

    @Test
    void liveUpdatesReachABrowserOverHttpAfterACommittedChange() throws Exception {
        MvcResult stream = mvc.perform(get("/api/public/schedules/" + DAY + "/stream").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
        MockHttpServletResponse response = stream.getResponse();
        assertThat(response.getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        // The first frame flushes the headers, so the browser's EventSource reports "open" at once.
        assertThat(response.getContentAsString()).contains("event:ready");

        publishDay(admin());

        // The broadcast is written by its own thread; wait for the whole frame.
        waitUntil(() -> contentOf(response).contains("\"reason\":\"published\""));
        assertThat(contentOf(response)).contains("event:schedule").contains("\"date\":\"" + DAY + "\"");
    }

    private static String contentOf(MockHttpServletResponse response) {
        try {
            return response.getContentAsString();
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Test
    void pagesAreSentWithBrowserSecurityHeaders() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", containsString("geolocation=(self)")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void registrationActivatesThePlayersOwnPermit() throws Exception {
        String code = requestCode("Avery@CourtWatch.test");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registration("Avery Test", "test-1001", "Avery@CourtWatch.test", code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.permitNumber").value("TEST-1001"));
        // Same email in different case: no code is even sent.
        mvc.perform(post("/api/auth/verification-code").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"avery@courtwatch.test\"}")).andExpect(status().isConflict());
        String otherCode = requestCode("other@courtwatch.test");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(registration("Other", "TEST-1002", "other@courtwatch.test", otherCode)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.permitNumber").value("TEST-1002"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"","email":"not-an-email","password":"short"}
                """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        String hash = jdbc.sql("SELECT password_hash FROM accounts WHERE permit_number = 'TEST-1001'")
                .query(String.class).single();
        assertThat(hash).startsWith("$2a$12$").doesNotContain("long-enough-1");
    }

    @Test
    void loginWorksWithPepperedPasswordAndRejectsWrongPassword() throws Exception {
        accounts.insert("Avery Test", "TEST-1001", "avery@courtwatch.test", passwords.encode("long-enough-1"),
                Account.Role.PLAYER);

        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "wrong-password")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "long-enough-1")).andExpect(status().isOk());
        // The permit number works as the login name too, in any case.
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "test-1001")
                .param("password", "long-enough-1")).andExpect(status().isOk());
    }

    @Test
    void longPasswordsWorkAndOlderHashesStillMatch() throws Exception {
        // 72 characters, the longest allowed, and 216 bytes in UTF-8: far past BCrypt's 72-byte input.
        String longest = "网球".repeat(36);
        accounts.insert("Avery Test", "TEST-1001", "avery@courtwatch.test", passwords.encode(longest), Account.Role.PLAYER);
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", longest)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "网球".repeat(35) + "网")).andExpect(status().isUnauthorized());

        // A hash made before the HMAC step (BCrypt of password + pepper) keeps working.
        String older = new BCryptPasswordEncoder(12).encode("long-enough-1" + "test-only-pepper");
        accounts.insert("Other Test", "TEST-1002", "other@courtwatch.test", older, Account.Role.PLAYER);
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "other@courtwatch.test")
                .param("password", "long-enough-1")).andExpect(status().isOk());
    }

    @Test
    void protectedEndpointsReturnStatusCodesInsteadOfRedirects() throws Exception {
        player("Avery Test", "TEST-1001");
        mvc.perform(get("/api/reports/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/reports").with(user("test-1001@courtwatch.test").roles("PLAYER")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/check-ins").contentType(MediaType.APPLICATION_JSON).content("{\"sessionId\":1}")
                .with(user("test-1001@courtwatch.test").roles("PLAYER")))
                .andExpect(status().isForbidden()); // Missing CSRF token.
        mvc.perform(get("/api/public/venues/fort-greene-park/schedules/2026-11-16")).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false));
        // Unknown addresses are a 404, not a logged server error: JSON for the API, the "Page not found" page
        // (rendered by the server's error page, which MockMvc does not run) for a browser.
        mvc.perform(get("/api/public/nope")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        mvc.perform(get("/nope.html").accept(MediaType.TEXT_HTML)).andExpect(status().isNotFound());
    }

    @Test
    void playerUploadsReportThroughMultipartEndpoint() throws Exception {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        // Step 1 at the courts: an on-site code, only from inside the venue area.
        mvc.perform(post("/api/reports/site-code").with(csrf()).with(user(avery.email())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"venue\":\"fort-greene-park\",\"court\":4,\"startTime\":\"10:00\",\"latitude\":"
                        + OUTSIDE_LAT + ",\"longitude\":" + OUTSIDE_LON + "}"))
                .andExpect(status().isBadRequest());
        String issued = mvc.perform(post("/api/reports/site-code").with(csrf()).with(user(avery.email()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"venue\":\"fort-greene-park\",\"court\":4,\"startTime\":\"10:00\",\"latitude\":"
                        + INSIDE_LAT + ",\"longitude\":" + INSIDE_LON + "}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String code = com.jayway.jsonpath.JsonPath.read(issued, "$.code");
        Number codeId = com.jayway.jsonpath.JsonPath.read(issued, "$.id");
        MockMultipartFile photo = new MockMultipartFile("photo", "entry.png", "image/png",
                SyntheticPhotos.entry("Avery Test", "TEST-1001", 4, "10:00", 0.95, code));

        mvc.perform(multipart("/api/reports").file(photo).param("siteCodeId", String.valueOf(codeId.longValue()))
                .param("venue", "fort-greene-park").param("court", "4").param("startTime", "10:00").param("playType", "singles")
                .param("latitude", String.valueOf(INSIDE_LAT)).param("longitude", String.valueOf(INSIDE_LON))
                .param("participantName", "Avery Test", "Guest Player")
                .param("participantPermit", "TEST-1001", "GUEST-77")
                .with(csrf()).with(user(avery.email()).roles("PLAYER")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PROCESSING"));

        drainJobs();
        mvc.perform(get("/api/public/venues/fort-greene-park/schedules/2026-11-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cells[?(@.court == 4 && @.time == '10:00')].state").value("CONFIRMED"));
    }
}
