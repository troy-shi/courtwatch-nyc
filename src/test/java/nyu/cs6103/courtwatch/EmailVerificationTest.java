package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.verification.EmailVerificationService;
import nyu.cs6103.courtwatch.web.ApiException;

@AutoConfigureMockMvc
class EmailVerificationTest extends PostgresIntegrationTest {

    private static final String EMAIL = "new.player@courtwatch.test";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EmailVerificationService verification;

    private ResultActions askForCode(String email) throws Exception {
        return mvc.perform(post("/api/auth/verification-code").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions register(String code) throws Exception {
        return mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"New Player","permitNumber":"nyc-20481","email":"%s","password":"long-enough-1","verificationCode":"%s"}
                """.formatted(EMAIL, code)));
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void accountIsCreatedOnlyWithTheEmailedCode() throws Exception {
        register("123456").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VERIFICATION_FAILED"));

        askForCode(EMAIL).andExpect(status().isOk()).andExpect(jsonPath("$.delivery").value("EMAIL"));
        String code = mailer.codeFor(EMAIL);
        assertThat(code).matches("\\d{6}");
        String stored = jdbc.sql("SELECT code_hash FROM email_verifications").query(String.class).single();
        assertThat(stored).hasSize(64).doesNotContain(code);

        register(wrong(code)).andExpect(status().isBadRequest());
        assertThat(count("SELECT count(*) FROM accounts")).isZero();

        register(code).andExpect(status().isCreated());
        assertThat(count("SELECT count(*) FROM accounts WHERE email = '" + EMAIL + "'")).isOne();
        // The code is consumed with the account, so it cannot be used again.
        assertThat(count("SELECT count(*) FROM email_verifications")).isZero();
        askForCode(EMAIL).andExpect(status().isConflict());
    }

    @Test
    void aPermitCanBeActivatedOnlyOnce() throws Exception {
        player("Existing Player", "NYC-20481");
        askForCode(EMAIL).andExpect(status().isOk());
        register(mailer.codeFor(EMAIL)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("contact an administrator")));
        assertThat(count("SELECT COUNT(*) FROM accounts")).isEqualTo(1);
    }

    @Test
    void theActivatedPermitIsThePlayersOwnNormalizedNumber() throws Exception {
        askForCode(EMAIL).andExpect(status().isOk());
        String code = mailer.codeFor(EMAIL);
        register(wrong(code)).andExpect(status().isBadRequest());
        register(code).andExpect(status().isCreated()).andExpect(jsonPath("$.permitNumber").value("NYC-20481"));
        drainJobs();
        assertThat(mailer.messages()).anyMatch(message -> message.to().equals(EMAIL)
                && message.subject().contains("Welcome") && message.text().contains("NYC-20481"));
    }

    @Test
    void simultaneousActivationsOfOnePermitLetOnlyOneSucceed() throws Exception {
        int clients = 20;
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            String email = "player" + i + "@courtwatch.test";
            verification.sendCode(email);
            emails.add(email);
        }
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<EmailVerificationService.Registered>> results = new ArrayList<>();
        for (String email : emails) {
            String code = mailer.codeFor(email);
            results.add(pool.submit(() -> {
                start.await();
                return verification.register("Player", "NYC-777", email, "long-enough-1", code);
            }));
        }
        start.countDown();
        int created = 0;
        for (Future<EmailVerificationService.Registered> result : results) {
            try {
                result.get(60, TimeUnit.SECONDS);
                created++;
            } catch (java.util.concurrent.ExecutionException duplicate) {
                assertThat(duplicate.getCause()).isInstanceOf(nyu.cs6103.courtwatch.web.ConflictException.class);
            }
        }
        pool.shutdown();

        assertThat(created).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM accounts WHERE permit_number = 'NYC-777'")).isEqualTo(1);
    }

    @Test
    void resendHasACooldownAndAnHourlyLimit() throws Exception {
        askForCode(EMAIL).andExpect(status().isOk());
        askForCode(EMAIL).andExpect(status().isTooManyRequests());

        // Sends 2 to 5, each after the 60-second cooldown.
        for (int i = 1; i <= 4; i++) {
            setTime(LocalTime.of(8, i, 1));
            askForCode(EMAIL).andExpect(status().isOk());
        }
        setTime(LocalTime.of(8, 10));
        askForCode(EMAIL).andExpect(status().isTooManyRequests());
        assertThat(mailer.sendCount()).isEqualTo(5);

        setTime(LocalTime.of(9, 0, 1));
        askForCode(EMAIL).andExpect(status().isOk());
        assertThat(mailer.sendCount()).isEqualTo(6);
    }

    @Test
    void codesExpireAndAllowOnlyFiveGuesses() throws Exception {
        askForCode(EMAIL).andExpect(status().isOk());
        String expired = mailer.codeFor(EMAIL);
        setTime(LocalTime.of(8, 10));
        register(expired).andExpect(status().isBadRequest());

        askForCode(EMAIL).andExpect(status().isOk());
        String code = mailer.codeFor(EMAIL);
        for (int i = 0; i < 5; i++) {
            register(wrong(code)).andExpect(status().isBadRequest());
        }
        // The sixth try fails even with the right code.
        register(code).andExpect(status().isBadRequest());
        assertThat(count("SELECT count(*) FROM accounts")).isZero();
        assertThat(count("SELECT attempts FROM email_verifications")).isEqualTo(5);
    }

    @Test
    void failedEmailCanBeRetriedImmediately() throws Exception {
        mailer.failNextSend();
        askForCode(EMAIL).andExpect(status().isServiceUnavailable());
        assertThat(count("SELECT count(*) FROM email_verifications")).isZero();

        askForCode(EMAIL).andExpect(status().isOk());
        assertThat(mailer.codeFor(EMAIL)).isNotNull();
    }

    @Test
    void simultaneousCodeRequestsSendExactlyOneEmail() throws Exception {
        int clients = 20;
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    verification.sendCode(EMAIL);
                    return true;
                } catch (ApiException exception) {
                    assertThat(exception.code()).isEqualTo("TOO_MANY_REQUESTS");
                    return false;
                }
            }));
        }
        start.countDown();
        int sent = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                sent++;
            }
        }
        pool.shutdown();

        assertThat(sent).isOne();
        assertThat(mailer.sendCount()).isOne();
        assertThat(count("SELECT count(*) FROM email_verifications")).isOne();
    }
}
