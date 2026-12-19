package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.time.LocalTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.admin.AccountAdminService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Administrators add, edit, disable, and delete accounts; an emailed link sets a new player's password, and a
 * player who forgot theirs asks for such a link.
 */
@AutoConfigureMockMvc
class AccountAdminTest extends PostgresIntegrationTest {
    @Autowired
    private nyu.cs6103.courtwatch.audit.AuditRepository audit;

    private static final Pattern LINK = Pattern.compile("/set-password\\.html#([A-Za-z0-9_-]+)");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AccountAdminService accountAdmin;
    @Autowired
    private ConfirmationService confirmations;
    @Autowired
    private PasswordEncoder passwords;
    @Autowired
    private EvidenceStorage storage;

    private MockHttpServletRequestBuilder as(Account admin, MockHttpServletRequestBuilder request) {
        return request.with(csrf()).with(user(admin.email()).roles("ADMIN")).contentType(MediaType.APPLICATION_JSON);
    }

    private ResultActions add(Account admin, String permit, String password) throws Exception {
        String passwordJson = password == null ? "null" : "\"" + password + "\"";
        return mvc.perform(as(admin, post("/api/admin/accounts")).content("""
                {"fullName":"Dana Example","permitNumber":"%s","email":"%s@courtwatch.test","password":%s}
                """.formatted(permit, permit.toLowerCase(), passwordJson)));
    }

    private ResultActions signIn(String login, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").with(csrf()).param("email", login).param("password", password));
    }

    private ResultActions useLink(String token, String password) throws Exception {
        return mvc.perform(post("/api/auth/password-link").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions forgot(String login) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\"}"));
    }

    private String linkTokenSentTo(String email) {
        String text = mailer.messages().stream().filter(message -> message.to().equals(email)).reduce((a, b) -> b)
                .orElseThrow().text();
        Matcher link = LINK.matcher(text);
        assertThat(link.find()).isTrue();
        return link.group(1);
    }

    @Test
    void anAddedPlayerSignsInWithThePasswordGivenInPerson() throws Exception {
        Account admin = admin();
        add(admin, "nyc-4242", "given-in-person").andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailDelivered").doesNotExist());

        assertThat(mailer.messages()).isEmpty();
        signIn("NYC-4242", "given-in-person").andExpect(status().isOk());
        signIn("nyc-4242@courtwatch.test", "given-in-person").andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM audit_events WHERE event_type = 'ACCOUNT_CREATED'")).isOne();
        // The same permit number cannot be added twice.
        add(admin, "NYC-4242", "another-one-1").andExpect(status().isConflict());
    }

    @Test
    void theEmailedLinkSetsThePasswordOnceAndSignsThePlayerIn() throws Exception {
        add(admin(), "NYC-5150", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailDelivered").value(true));
        String token = linkTokenSentTo("nyc-5150@courtwatch.test");
        // Only a hash of the secret is stored, and nobody can sign in before the player sets a password.
        assertThat(jdbc.sql("SELECT token_hash FROM password_links").query(String.class).single()).doesNotContain(token);

        MockHttpSession session = (MockHttpSession) useLink(token, "chosen-by-me").andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.permitNumber").value("NYC-5150"));
        signIn("NYC-5150", "chosen-by-me").andExpect(status().isOk());

        useLink(token, "second-try-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("LINK_INVALID"));
        assertThat(count("SELECT count(*) FROM password_links")).isZero();
    }

    @Test
    void aLinkStopsWorkingAfterADayAndANewLinkReplacesTheOldOne() throws Exception {
        Account admin = admin();
        add(admin, "NYC-6000", null).andExpect(status().isCreated());
        String first = linkTokenSentTo("nyc-6000@courtwatch.test");
        long id = accounts.findByLogin("NYC-6000").orElseThrow().id();

        mvc.perform(as(admin, post("/api/admin/accounts/" + id + "/password")).content("{\"password\":null}"))
                .andExpect(status().isOk());
        String second = linkTokenSentTo("nyc-6000@courtwatch.test");
        useLink(first, "chosen-by-me").andExpect(status().isBadRequest());

        adjustableClock().freezeAt(clock.instant().atZone(venueZone).plusHours(25));
        useLink(second, "chosen-by-me").andExpect(status().isBadRequest());
    }

    @Test
    void anAdministratorEditsAPlayerAndResetsThePassword() throws Exception {
        Account admin = admin();
        Account dana = player("Dana Example", "NYC-7000");
        player("Taken Already", "NYC-7001");

        mvc.perform(as(admin, put("/api/admin/accounts/" + dana.id())).content("""
                {"fullName":"Dana Q. Example","permitNumber":"nyc-7002","email":"dana@courtwatch.test"}
                """)).andExpect(status().isOk());
        Account edited = accounts.findById(dana.id()).orElseThrow();
        assertThat(edited.fullName()).isEqualTo("Dana Q. Example");
        assertThat(edited.permitNumber()).isEqualTo("NYC-7002");
        mvc.perform(as(admin, put("/api/admin/accounts/" + dana.id())).content("""
                {"fullName":"Dana","permitNumber":"NYC-7001","email":"dana@courtwatch.test"}
                """)).andExpect(status().isConflict());

        mvc.perform(as(admin, post("/api/admin/accounts/" + dana.id() + "/password"))
                .content("{\"password\":\"new-password-1\"}")).andExpect(status().isOk());
        signIn("NYC-7002", "new-password-1").andExpect(status().isOk());
    }

    @Test
    void aNewPermitNumberCarriesTodaysBookingSoTheOneADayRuleStillHolds() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account dana = player("Dana Example", "NYC-7100");
        Account partner = player("Blair Sample", "NYC-7101");
        long reportId = submitMatchingSingles(dana, participant(partner), 2, "10:00").reportId();
        confirmations.confirm(reportId, null);

        mvc.perform(as(admin, put("/api/admin/accounts/" + dana.id())).content("""
                {"fullName":"Dana Example","permitNumber":"NYC-7199","email":"dana@courtwatch.test"}
                """)).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM session_participants WHERE account_id = " + dana.id()
                + " AND permit_number = 'NYC-7199' AND released_at IS NULL")).isEqualTo(1);
        // Under the new number, a second booking today is still refused by the same unique index.
        Account other = player("Other Partner", "NYC-7102");
        long second = submitMatchingSingles(accounts.findById(dana.id()).orElseThrow(), participant(other), 3, "12:00")
                .reportId();
        assertThat(confirmations.confirm(second, null).outcome()).isNotEqualTo(ConfirmationService.Outcome.CONFIRMED);
    }

    @Test
    void deletingRemovesAnUnusedAccountAndErasesAUsedOneButKeepsItsRecords() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account unused = player("Never Played", "NYC-8000");
        Account used = player("Avery Test", "TEST-1001");
        Account partner = player("Blair Sample", "TEST-1002");
        long reportId = submitMatchingSingles(used, participant(partner), 2, "10:00").reportId();
        long sessionId = confirmations.confirm(reportId, null).sessionId();
        String photoName = jdbc.sql("SELECT storage_name FROM evidence_files WHERE report_id = :id").param("id", reportId)
                .query(String.class).single();
        assertThat(Files.exists(storage.resolve("original", photoName))).isTrue();

        mvc.perform(as(admin, delete("/api/admin/accounts/" + unused.id())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("REMOVED"));
        assertThat(accounts.findById(unused.id())).isEmpty();

        jdbc.sql("UPDATE reports SET note = 'Avery Test signed this line.' WHERE id = :id").param("id", reportId).update();
        mvc.perform(as(admin, delete("/api/admin/accounts/" + used.id())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("ERASED"));
        assertThat(count("SELECT count(*) FROM reports WHERE note IS NOT NULL")).isZero();
        Account erased = accounts.findById(used.id()).orElseThrow();
        assertThat(erased.status()).isEqualTo(Account.Status.DELETED);
        assertThat(erased.fullName()).isEqualTo("Deleted player");
        assertThat(erased.permitNumber()).isEqualTo("DELETED-" + used.id());
        assertThat(erased.email()).doesNotContain("test-1001");
        // The report and the session stay, without the player's name or permit number.
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT count(*) FROM session_participants WHERE session_id = " + sessionId)).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM report_participants WHERE permit_number = 'TEST-1001' OR full_name = 'Avery Test'"))
                .isZero();
        assertThat(count("SELECT count(*) FROM audit_events WHERE aggregate_type = 'ACCOUNT' AND aggregate_id = "
                + used.id() + " AND details LIKE '%TEST-1001%'")).isZero();
        // The photo the player sent shows their handwriting: its file is gone, the row says it was erased.
        assertThat(count("SELECT count(*) FROM evidence_files WHERE report_id = " + reportId
                + " AND processing_status = 'ERASED'")).isEqualTo(1);
        assertThat(Files.exists(storage.resolve("original", photoName))).isFalse();

        // The freed permit number can belong to a new account; a deleted account cannot be changed again.
        add(admin, "TEST-1001", "a-new-player-1").andExpect(status().isCreated());
        mvc.perform(as(admin, post("/api/admin/accounts/" + used.id() + "/enable"))).andExpect(status().isConflict());
    }

    @Test
    void administratorsCannotChangeThemselvesOrAnotherAdministrator() throws Exception {
        Account admin = admin();
        long other = accounts.insert("Other Admin", "ADMIN-TEST-2", "admin2@courtwatch.test", "x", Account.Role.ADMIN);

        mvc.perform(as(admin, delete("/api/admin/accounts/" + admin.id()))).andExpect(status().isConflict());
        mvc.perform(as(admin, post("/api/admin/accounts/" + other + "/disable"))).andExpect(status().isConflict());
        assertThat(accounts.findById(other).orElseThrow().status()).isEqualTo(Account.Status.ACTIVE);
    }

    @Test
    void simultaneousAddsOfOnePermitLetOnlyOneSucceed() throws Exception {
        Account admin = admin();
        List<Boolean> created = runTogether(20, () -> {
            try {
                accountAdmin.create("Player", "NYC-777", "p" + System.nanoTime() + "@courtwatch.test", "long-enough-1",
                        admin.id(), "http://localhost");
                return true;
            } catch (ConflictException duplicate) {
                return false;
            }
        });

        assertThat(created).containsOnlyOnce(true);
        assertThat(count("SELECT count(*) FROM accounts WHERE permit_number = 'NYC-777'")).isOne();
    }

    @Test
    void theAccountListComesOnePageAtATime() throws Exception {
        Account admin = admin();
        for (int i = 1; i <= 24; i++) {
            player("Player " + i, "PAGE-" + i);
        }

        mvc.perform(as(admin, get("/api/admin/accounts?page=0")))
                .andExpect(jsonPath("$.total").value(25))
                .andExpect(jsonPath("$.items.length()").value(20));
        mvc.perform(as(admin, get("/api/admin/accounts?page=1")))
                .andExpect(jsonPath("$.items.length()").value(5));
        mvc.perform(as(admin, get("/api/admin/accounts?q=page-2")))
                .andExpect(jsonPath("$.total").value(6));
    }

    @Test
    void accountsFilterByStatusAndKeepTotalsOnAnEmptyPage() throws Exception {
        Account admin = admin();
        Account disabled = player("Disabled player", "DISABLED-1");
        player("Active player", "ACTIVE-1");
        accountAdmin.setStatus(disabled.id(), Account.Status.DISABLED, admin.id());
        mvc.perform(as(admin, get("/api/admin/accounts").param("status", "DISABLED")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(disabled.id()));
        mvc.perform(as(admin, get("/api/admin/accounts").param("status", "DISABLED").param("page", "8")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(as(admin, get("/api/admin/accounts").param("status", "ACTIVE").param("q", "DISABLED-1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void activityHistoryFiltersAndPaginatesAcrossNewYorkDates() throws Exception {
        Account admin = admin();
        Account target = player("History target", "HISTORY-1");
        var at = java.time.OffsetDateTime.parse("2026-11-16T13:00:00Z");
        for (int i = 0; i < 23; i++) audit.record(admin.id(), "ACCOUNT_UPDATED", "ACCOUNT", target.id(), "Change " + i, at.plusSeconds(i));
        // This UTC date is Nov 15 in New York, so it must not enter the Nov 16 filter.
        audit.record(admin.id(), "VENUE_UPDATED", "VENUE", venue().id(), "100% checked", java.time.OffsetDateTime.parse("2026-11-16T00:30:00Z"));
        mvc.perform(as(admin, get("/api/admin/audit/search").param("date", DAY.toString()).param("type", "ACCOUNT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(23))
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].targetName").value("History target"));
        mvc.perform(as(admin, get("/api/admin/audit/search").param("date", DAY.toString()).param("page", "1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3));
        mvc.perform(as(admin, get("/api/admin/audit/search").param("date", DAY.minusDays(1).toString()).param("q", "%")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].targetName").value(venue().name()));
        mvc.perform(get("/api/admin/audit/search").with(user(target.email()).roles("PLAYER"))).andExpect(status().isForbidden());
    }

    @Test
    void anAdministratorFindsAPlayerByNameAndWarnsThem() throws Exception {
        Account admin = admin();
        Account target = player("test1", "PICK-1");
        for (int i = 10; i < 15; i++) {
            player("test" + i, "PICK-" + i);
        }
        // The exact name comes first, although the other matches are newer.
        mvc.perform(as(admin, get("/api/admin/accounts?q=TEST1")))
                .andExpect(jsonPath("$.total").value(6)).andExpect(jsonPath("$.items[0].id").value(target.id()));

        String warning = "{\"accountId\":%d,\"reason\":\"SUSPECTED_FALSE_REPORT\",\"comment\":\"The sheet was right.\"}";
        mvc.perform(post("/api/admin/warnings").with(csrf()).with(user(target.email()).roles("PLAYER"))
                .contentType(MediaType.APPLICATION_JSON).content(warning.formatted(target.id()))).andExpect(status().isForbidden());
        mvc.perform(as(admin, post("/api/admin/warnings")).content(warning.formatted(admin.id())))
                .andExpect(status().isBadRequest());
        mvc.perform(as(admin, post("/api/admin/warnings")).content(warning.formatted(target.id())))
                .andExpect(status().isCreated());

        mvc.perform(as(target, get("/api/warnings/mine"))).andExpect(jsonPath("$.confirmedCount").value(1))
                .andExpect(jsonPath("$.warnings[0].comment").value("The sheet was right."));
    }

    @Test
    void aForgottenPasswordIsResetFromAnEmailedLinkAtMostOnceAMinute() throws Exception {
        Account dana = player("Dana Example", "NYC-9100");
        Account disabled = player("Gone Away", "NYC-9101");
        accounts.setStatus(disabled.id(), Account.Status.DISABLED);

        // The same answer for an unknown login, a disabled account, an administrator, and a player: nobody learns who has an account.
        forgot("nobody@courtwatch.test").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT_IF_FOUND"));
        forgot("NYC-9101").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT_IF_FOUND"));
        // Nor does an administrator get a link: resetting by email is for players only.
        forgot(admin().email()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT_IF_FOUND"));
        assertThat(mailer.messages()).isEmpty();

        forgot("nyc-9100").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT_IF_FOUND"));
        assertThat(mailer.messages()).singleElement().satisfies(message -> {
            assertThat(message.to()).isEqualTo(dana.email());
            assertThat(message.subject()).contains("Reset");
        });
        String first = linkTokenSentTo(dana.email());

        // A second request within the minute sends nothing and keeps the first link working.
        forgot(dana.email()).andExpect(status().isOk());
        assertThat(mailer.messages()).hasSize(1);
        setTime(LocalTime.of(8, 1, 1));
        forgot(dana.email()).andExpect(status().isOk());
        assertThat(mailer.messages()).hasSize(2);
        String second = linkTokenSentTo(dana.email());

        useLink(first, "chosen-by-me").andExpect(status().isBadRequest());
        useLink(second, "chosen-by-me").andExpect(status().isOk());
        signIn("NYC-9100", "chosen-by-me").andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM audit_events WHERE event_type = 'PASSWORD_RESET_REQUESTED'")).isEqualTo(2);
    }

    @Test
    void repeatedWrongPasswordsNeverLockTheAccount() throws Exception {
        accounts.insert("Dana Example", "NYC-9200", "nyc-9200@courtwatch.test", passwords.encode("right-password"),
                Account.Role.PLAYER);
        for (int i = 0; i < 8; i++) {
            signIn("NYC-9200", "wrong-password").andExpect(status().isUnauthorized());
        }
        signIn("NYC-9200", "right-password").andExpect(status().isOk());
    }
}
