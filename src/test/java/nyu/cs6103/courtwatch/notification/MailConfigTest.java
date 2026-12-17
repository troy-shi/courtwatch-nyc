package nyu.cs6103.courtwatch.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.support.RecordingMailer;

class MailConfigTest {

    @Test
    void onlyTheListedInboxesGetRealEmailAndTheRestIsLogged() {
        RecordingMailer smtp = new RecordingMailer();
        Mailer mailer = MailConfig.limited(smtp, MailConfig.logOnly(true), List.of("Owner@Example.com", " second@example.com"));

        mailer.send("owner@example.com", "Reset", "link");
        mailer.send("second@example.com", "Confirmed", "court 1");
        mailer.send("test2@player.com", "Confirmed", "court 1");

        assertThat(smtp.messages()).extracting(RecordingMailer.Message::to).containsExactly("owner@example.com", "second@example.com");
        // The pages say honestly whether an email was sent.
        assertThat(mailer.delivers("OWNER@example.com")).isTrue();
        assertThat(mailer.delivers("test2@player.com")).isFalse();
    }
}
