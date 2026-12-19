package nyu.cs6103.courtwatch.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "courtwatch")
public record CourtWatchProperties(
        String passwordPepper,
        String sheetSecret,
        String uploadDir,
        String timeZone,
        boolean adjustableClock,
        boolean demoMode,
        String publicUrl,
        EvidenceExecutor evidenceExecutor,
        Jobs jobs,
        Mail mail,
        Verification verification,
        BootstrapAdmin bootstrapAdmin) {

    public record EvidenceExecutor(int workers, int queueCapacity) {
    }

    /**
     * autoPoll is turned off in tests so they can drain the job table deterministically.
     */
    public record Jobs(boolean autoPoll, long pollMillis, int maxAttempts, long leaseSeconds, long retryDelaySeconds) {
    }

    /**
     * SMTP settings; an empty host means no email is sent. {@code neverTo}: domains whose addresses are made up (the
     * demo players' {@code player.com} may belong to strangers), so their email is only logged. {@code onlyTo}: when
     * set, only these addresses get real email.
     */
    public record Mail(String host, int port, boolean ssl, String username, String password, String from,
            List<String> onlyTo, List<String> neverTo) {
    }

    public record Verification(int codeTtlMinutes, int resendCooldownSeconds, int maxSendsPerHour, int maxAttempts) {
    }

    public record BootstrapAdmin(String email, String password, String name, String permitNumber) {
    }
}
