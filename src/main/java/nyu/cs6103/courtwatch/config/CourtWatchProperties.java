package nyu.cs6103.courtwatch.config;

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
        Ocr ocr,
        BootstrapAdmin bootstrapAdmin) {

    public record EvidenceExecutor(int workers, int queueCapacity) {
    }

    /**
     * autoPoll is turned off in tests so they can drain the job table deterministically.
     */
    public record Jobs(boolean autoPoll, long pollMillis, int maxAttempts, long leaseSeconds, long retryDelaySeconds) {
    }

    /** SMTP settings; an empty host means no email is sent. */
    /** {@code redirectTo}: when set, every email goes to this one test inbox instead of the real recipient. */
    public record Mail(String host, int port, boolean ssl, String username, String password, String from,
            String redirectTo) {
    }

    public record Verification(int codeTtlMinutes, int resendCooldownSeconds, int maxSendsPerHour, int maxAttempts) {
    }

    /** claudeThinking: let the claude engine think before answering (slower; off reads the sheet directly). */
    public record Ocr(String engine, double confidenceThreshold, boolean claudeThinking) {
    }

    public record BootstrapAdmin(String email, String password, String name, String permitNumber) {
    }
}
