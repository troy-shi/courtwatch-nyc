package nyu.cs6103.courtwatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "courtwatch")
public record CourtWatchProperties(
        String passwordPepper,
        String uploadDir,
        String timeZone,
        boolean adjustableClock,
        boolean demoMode,
        Venue venue,
        EvidenceExecutor evidenceExecutor,
        Jobs jobs,
        Mail mail,
        Verification verification,
        Ocr ocr,
        BootstrapAdmin bootstrapAdmin) {

    public record Venue(String name, double latitude, double longitude, double radiusMeters) {
    }

    public record EvidenceExecutor(int workers, int queueCapacity) {
    }

    /**
     * autoPoll is turned off in tests so they can drain the job table deterministically.
     */
    public record Jobs(boolean autoPoll, long pollMillis, int maxAttempts, long leaseSeconds, long retryDelaySeconds) {
    }

    /** SMTP settings; an empty host means no email is sent. */
    public record Mail(String host, int port, boolean ssl, String username, String password, String from) {
    }

    public record Verification(int codeTtlMinutes, int resendCooldownSeconds, int maxSendsPerHour, int maxAttempts) {
    }

    public record Ocr(String engine, double confidenceThreshold) {
    }

    public record BootstrapAdmin(String email, String password, String name, String permitNumber) {
    }
}
