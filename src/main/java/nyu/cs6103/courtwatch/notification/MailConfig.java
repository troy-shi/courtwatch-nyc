package nyu.cs6103.courtwatch.notification;

import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.util.StringUtils;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.verification.VerificationMailer;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/**
 * One mail channel for the whole app: SMTP when a mail host is configured, otherwise the server log.
 * Registration codes refuse the log channel outside the labeled demo profile, so accounts are never
 * created unverified by accident.
 */
@Configuration
public class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    Mailer mailer(CourtWatchProperties properties) {
        CourtWatchProperties.Mail mail = properties.mail();
        if (mail != null && StringUtils.hasText(mail.host())) {
            return smtp(mail);
        }
        boolean demo = properties.demoMode();
        log.warn("No mail server configured; emails are written to this log{}", demo ? " (demo profile)" : " without content");
        return new Mailer() {
            @Override
            public boolean delivers() {
                return false;
            }

            @Override
            public void send(String to, String subject, String text) {
                if (demo) {
                    log.warn("DEMO ONLY (no mail server): email to {}: {} | {}", to, subject, text.replace('\n', ' '));
                } else {
                    log.info("Email not sent (no mail server): {}", subject);
                }
            }
        };
    }

    @Bean
    VerificationMailer verificationMailer(Mailer mailer, CourtWatchProperties properties) {
        return new VerificationMailer() {
            @Override
            public Delivery delivery() {
                return mailer.delivers() ? Delivery.EMAIL : Delivery.SERVER_LOG;
            }

            @Override
            public void send(String email, String code, int validMinutes) {
                if (!mailer.delivers() && !properties.demoMode()) {
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_NOT_CONFIGURED",
                            "Email delivery is not set up on this server, so new accounts cannot be verified.");
                }
                mailer.send(email, "CourtWatch NYC verification code", "Your CourtWatch NYC verification code is "
                        + code + ".\n\nIt expires in " + validMinutes + " minutes. If you did not ask for it, you can "
                        + "ignore this email.");
            }
        };
    }

    private static Mailer smtp(CourtWatchProperties.Mail mail) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(mail.host());
        sender.setPort(mail.port());
        sender.setUsername(mail.username());
        sender.setPassword(mail.password());
        sender.setDefaultEncoding("UTF-8");
        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", String.valueOf(StringUtils.hasText(mail.username())));
        props.put(mail.ssl() ? "mail.smtp.ssl.enable" : "mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        String from = StringUtils.hasText(mail.from()) ? mail.from() : mail.username();

        return new Mailer() {
            @Override
            public boolean delivers() {
                return true;
            }

            @Override
            public void send(String to, String subject, String text) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(to);
                message.setSubject(subject);
                message.setText(text);
                try {
                    sender.send(message);
                } catch (MailException exception) {
                    log.warn("Could not send email: {}", exception.getClass().getSimpleName());
                    throw new RetryLaterException("We could not send the email right now. Try again in a minute.", 60);
                }
            }
        };
    }
}
