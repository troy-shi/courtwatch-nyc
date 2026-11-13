package nyu.cs6103.courtwatch.verification;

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
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/**
 * Chooses how codes are delivered: SMTP when a mail host is configured, the server log in the
 * labeled demo profile, and otherwise registration is unavailable rather than silently unverified.
 */
@Configuration
public class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    VerificationMailer verificationMailer(CourtWatchProperties properties) {
        CourtWatchProperties.Mail mail = properties.mail();
        if (mail != null && StringUtils.hasText(mail.host())) {
            return smtp(mail);
        }
        if (properties.demoMode()) {
            log.warn("No mail server configured; demo profile prints verification codes to this log");
            return new VerificationMailer() {
                @Override
                public Delivery delivery() {
                    return Delivery.SERVER_LOG;
                }

                @Override
                public void send(String email, String code, int validMinutes) {
                    log.warn("DEMO ONLY (no mail server): verification code for {} is {}", email, code);
                }
            };
        }
        return new VerificationMailer() {
            @Override
            public Delivery delivery() {
                return Delivery.EMAIL;
            }

            @Override
            public void send(String email, String code, int validMinutes) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_NOT_CONFIGURED",
                        "Email delivery is not set up on this server, so new accounts cannot be verified.");
            }
        };
    }

    private static VerificationMailer smtp(CourtWatchProperties.Mail mail) {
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

        return new VerificationMailer() {
            @Override
            public Delivery delivery() {
                return Delivery.EMAIL;
            }

            @Override
            public void send(String email, String code, int validMinutes) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(email);
                message.setSubject("CourtWatch NYC verification code");
                message.setText("Your CourtWatch NYC verification code is " + code + ".\n\n"
                        + "It expires in " + validMinutes + " minutes. If you did not try to create an account, "
                        + "you can ignore this email.");
                try {
                    sender.send(message);
                } catch (MailException exception) {
                    log.warn("Could not send verification email: {}", exception.getClass().getSimpleName());
                    throw new RetryLaterException("We could not send the email right now. Try again in a minute.", 60);
                }
            }
        };
    }
}
