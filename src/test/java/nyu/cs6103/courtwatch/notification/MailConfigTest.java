package nyu.cs6103.courtwatch.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.support.RecordingMailer;

class MailConfigTest {

    @Test
    void realInboxesGetEmailAndMadeUpAddressesAreOnlyLogged() {
        RecordingMailer smtp = new RecordingMailer();
        Mailer mailer = MailConfig.limited(smtp, MailConfig.logOnly(true), List.of(), List.of("Player.com", " courtwatch.test"));

        mailer.send("teacher@nyu.edu", "Set your password", "link");
        mailer.send("someone@gmail.com", "Confirmed", "court 1");
        mailer.send("test2@player.com", "Confirmed", "court 1");
        mailer.send("admin@courtwatch.test", "Reset", "link");
        mailer.send("reader@example.com", "Reset", "link");
        mailer.send("demo@sheet.test", "Reset", "link");

        assertThat(smtp.messages()).extracting(RecordingMailer.Message::to).containsExactly("teacher@nyu.edu", "someone@gmail.com");
        // The pages say honestly whether an email was sent.
        assertThat(mailer.delivers("Teacher@NYU.edu")).isTrue();
        assertThat(mailer.delivers("TEST2@Player.com")).isFalse();
        assertThat(mailer.delivers("reader@example.org")).isFalse();
    }

    @Test
    void anAllowListStillLimitsRealEmailToTheListedInboxes() {
        RecordingMailer smtp = new RecordingMailer();
        Mailer mailer = MailConfig.limited(smtp, MailConfig.logOnly(true), List.of("Owner@NYU.edu", " second@gmail.com"), List.of("player.com"));

        mailer.send("owner@nyu.edu", "Reset", "link");
        mailer.send("second@gmail.com", "Confirmed", "court 1");
        mailer.send("other@gmail.com", "Confirmed", "court 1");

        assertThat(smtp.messages()).extracting(RecordingMailer.Message::to).containsExactly("owner@nyu.edu", "second@gmail.com");
        assertThat(mailer.delivers("other@gmail.com")).isFalse();
    }
}
