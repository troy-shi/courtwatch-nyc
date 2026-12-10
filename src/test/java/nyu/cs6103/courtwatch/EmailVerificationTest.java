package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.verification.EmailVerificationService;
import nyu.cs6103.courtwatch.web.ApiException;

/** A player moves their account to a new email only with the code sent to that address. */
@AutoConfigureMockMvc
class EmailVerificationTest extends PostgresIntegrationTest {

    private static final String EMAIL = "new.address@courtwatch.test";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EmailVerificationService verification;

    private Account dana;

    @BeforeEach
    void signedInPlayer() {
        dana = player("Dana Example", "NYC-20481");
    }

    private ResultActions askForCode(String email) throws Exception {
        return mvc.perform(post("/api/account/email/code").with(csrf()).with(user(dana.email()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions changeEmail(String code) throws Exception {
        return mvc.perform(post("/api/account/email").with(csrf()).with(user(dana.email()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"));
    }

    private String currentEmail() {
        return accounts.findById(dana.id()).orElseThrow().email();
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void theEmailChangesOnlyWithTheEmailedCode() throws Exception {
        changeEmail("123456").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VERIFICATION_FAILED"));

        askForCode(EMAIL).andExpect(status().isOk()).andExpect(jsonPath("$.delivery").value("EMAIL"));
        String code = mailer.codeFor(EMAIL);
        assertThat(code).matches("\\d{6}");
        String stored = jdbc.sql("SELECT code_hash FROM email_verifications").query(String.class).single();
        assertThat(stored).hasSize(64).doesNotContain(code);

        changeEmail(wrong(code)).andExpect(status().isBadRequest());
        assertThat(currentEmail()).isEqualTo(dana.email());

        changeEmail(code).andExpect(status().isOk());
        assertThat(currentEmail()).isEqualTo(EMAIL);
        // The code is consumed with the change, so it cannot be used again.
        assertThat(count("SELECT count(*) FROM email_verifications")).isZero();
    }

    @Test
    void anAddressAnotherAccountUsesGetsNoCode() throws Exception {
        player("Other Player", "NYC-20482");
        askForCode("NYC-20482@CourtWatch.test").andExpect(status().isConflict());
        assertThat(mailer.sendCount()).isZero();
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
        changeEmail(expired).andExpect(status().isBadRequest());

        askForCode(EMAIL).andExpect(status().isOk());
        String code = mailer.codeFor(EMAIL);
        for (int i = 0; i < 5; i++) {
            changeEmail(wrong(code)).andExpect(status().isBadRequest());
        }
        // The sixth try fails even with the right code.
        changeEmail(code).andExpect(status().isBadRequest());
        assertThat(currentEmail()).isEqualTo(dana.email());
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
        List<Boolean> sent = runTogether(20, () -> {
            try {
                verification.sendCode(EMAIL);
                return true;
            } catch (ApiException exception) {
                assertThat(exception.code()).isEqualTo("TOO_MANY_REQUESTS");
                return false;
            }
        });

        assertThat(sent).containsOnlyOnce(true);
        assertThat(mailer.sendCount()).isOne();
        assertThat(count("SELECT count(*) FROM email_verifications")).isOne();
    }
}
