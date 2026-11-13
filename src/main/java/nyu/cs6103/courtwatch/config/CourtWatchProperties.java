package nyu.cs6103.courtwatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "courtwatch")
public record CourtWatchProperties(
        String passwordPepper,
        String uploadDir,
        Venue venue,
        EvidenceExecutor evidenceExecutor,
        BootstrapAdmin bootstrapAdmin) {

    public record Venue(String name, double latitude, double longitude, double radiusMeters) {
    }

    public record EvidenceExecutor(int workers, int queueCapacity) {
    }

    public record BootstrapAdmin(String email, String password, String name, String permitNumber) {
    }
}
