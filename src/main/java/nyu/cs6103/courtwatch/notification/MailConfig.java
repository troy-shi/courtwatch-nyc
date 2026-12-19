package nyu.cs6103.courtwatch.notification;

import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.util.CollectionUtils;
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
        Mailer logged = logOnly(properties.demoMode());
        if (mail == null || !StringUtils.hasText(mail.host())) {
            log.warn("No mail server configured; emails are written to this log{}", properties.demoMode() ? " (demo profile)" : " without content");
            return logged;
        }
        List<String> onlyTo = CollectionUtils.isEmpty(mail.onlyTo()) ? List.of() : mail.onlyTo();
        List<String> neverTo = CollectionUtils.isEmpty(mail.neverTo()) ? List.of() : mail.neverTo();
        if (!onlyTo.isEmpty()) {
            log.warn("Only the {} addresses in COURTWATCH_MAIL_ONLY_TO get real email; the rest is written to this log", onlyTo.size());
        }
        log.info("Email to {} and to reserved test domains is written to this log, not sent", neverTo);
        return limited(smtp(mail), logged, onlyTo, neverTo);
    }

    /** Domains reserved for tests and examples (RFC 2606): no real inbox can be there. */
    private static final Set<String> RESERVED = Set.of("example.com", "example.net", "example.org");
    private static final List<String> RESERVED_ENDINGS = List.of(".test", ".example", ".invalid", ".localhost");

    /**
     * Real email for real inboxes; everything else goes to the log channel. An address is skipped when its domain is
     * one of {@code neverTo} (the made-up domains of the demo accounts) or reserved for tests, and, when
     * {@code onlyTo} lists any addresses, when it is not one of them.
     */
    static Mailer limited(Mailer channel, Mailer logged, List<String> onlyTo, List<String> neverTo) {
        Set<String> allowed = onlyTo.stream().map(MailConfig::normalize).collect(Collectors.toSet());
        Set<String> skipped = neverTo.stream().map(MailConfig::normalize).collect(Collectors.toSet());
        Predicate<String> real = (to) -> {
            String address = normalize(to);
            String domain = address.substring(address.lastIndexOf('@') + 1);
            boolean madeUp = skipped.contains(domain) || RESERVED.contains(domain)
                    || RESERVED_ENDINGS.stream().anyMatch(domain::endsWith);
            return !madeUp && (allowed.isEmpty() || allowed.contains(address));
        };
        return new Mailer() {
            @Override
            public boolean delivers(String to) {
                return real.test(to) && channel.delivers(to);
            }

            @Override
            public void send(String to, String subject, String text) {
                (real.test(to) ? channel : logged).send(to, subject, text);
            }
        };
    }

    private static String normalize(String address) {
        return address.trim().toLowerCase(Locale.ROOT);
    }

    static Mailer logOnly(boolean demo) {
        return new Mailer() {
            @Override
            public boolean delivers(String to) {
                return false;
            }

            @Override
            public void send(String to, String subject, String text) {
                if (demo) {
                    log.warn("DEMO ONLY (not sent): email to {}: {} | {}", to, subject, text.replace('\n', ' '));
                } else {
                    log.info("Email not sent: {}", subject);
                }
            }
        };
    }

    @Bean
    VerificationMailer verificationMailer(Mailer mailer, CourtWatchProperties properties) {
        return new VerificationMailer() {
            @Override
            public Delivery delivery(String email) {
                return mailer.delivers(email) ? Delivery.EMAIL : Delivery.SERVER_LOG;
            }

            @Override
            public void send(String email, String code, int validMinutes) {
                if (!mailer.delivers(email) && !properties.demoMode()) {
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_NOT_CONFIGURED",
                            "Email delivery is not set up on this server, so a new email address cannot be verified.");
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
            public boolean delivers(String to) {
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
