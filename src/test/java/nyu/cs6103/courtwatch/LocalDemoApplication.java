package nyu.cs6103.courtwatch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.SpringApplication;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * One-command local demo: starts a real PostgreSQL from bundled binaries (no install or Docker
 * needed), then runs the app with the labeled demo profile. Run with {@code ./mvnw spring-boot:test-run}.
 * Data lives in .courtwatch-demo/; delete that folder to reset the demo.
 */
public final class LocalDemoApplication {

    private static final Path DEMO_DIR = Path.of(".courtwatch-demo");
    private static final int POSTGRES_PORT = 54329;

    private LocalDemoApplication() {
    }

    public static void main(String[] args) throws IOException {
        Path dataDir = DEMO_DIR.resolve("postgres");
        Files.createDirectories(dataDir);
        EmbeddedPostgres postgres = EmbeddedPostgres.builder()
                .setDataDirectory(dataDir)
                .setCleanDataDirectory(false)
                .setPort(POSTGRES_PORT)
                .start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                postgres.close();
            } catch (IOException ignored) {
                // Shutting down anyway.
            }
        }));

        System.setProperty("spring.datasource.url", postgres.getJdbcUrl("postgres", "postgres"));
        System.setProperty("spring.datasource.username", "postgres");
        System.setProperty("spring.datasource.password", "postgres");
        System.setProperty("courtwatch.upload-dir", DEMO_DIR.resolve("uploads").toString());
        System.setProperty("logging.level.io.zonky.test.db.postgres", "WARN");

        SpringApplication application = new SpringApplication(CourtWatchNycApplication.class);
        application.setAdditionalProfiles("demo");
        application.run(args);
    }
}
