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

@AutoConfigureMockMvc
class WebApiTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private PasswordEncoder passwords;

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
        // 72 characters (3 bytes each in UTF-8), the longest allowed, and 216 bytes: far past BCrypt's 72-byte input.
        String longest = "€€".repeat(36);
        accounts.insert("Avery Test", "TEST-1001", "avery@courtwatch.test", passwords.encode(longest), Account.Role.PLAYER);
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", longest)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "avery@courtwatch.test")
                .param("password", "€€".repeat(35) + "€")).andExpect(status().isUnauthorized());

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
        // The paper sheet's QR code is for administrators only: a player who had it could print a sheet at home.
        String sheetCode = "/api/admin/venues/fort-greene-park/sheet-qr.svg?date=2026-11-16";
        mvc.perform(get(sheetCode)).andExpect(status().isUnauthorized());
        mvc.perform(get(sheetCode).with(user("test-1001@courtwatch.test").roles("PLAYER"))).andExpect(status().isForbidden());
        mvc.perform(get(sheetCode).with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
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
        // A photo of today's sheet, sent from inside the venue area.
        MockMultipartFile photo = new MockMultipartFile("photo", "entry.png", "image/png", sheetPhoto(DAY));

        mvc.perform(multipart("/api/reports").file(photo)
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
