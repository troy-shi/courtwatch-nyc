package nyu.cs6103.courtwatch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * One-command local demo: starts a real PostgreSQL from bundled binaries (no install or Docker
 * needed), then runs the app with the labeled demo profile. Run with {@code ./mvnw spring-boot:test-run}.
 * Data lives in .courtwatch-demo/; delete that folder to reset the demo. A second, separate instance
 * can use {@code -Dcourtwatch.demo-dir=...} and {@code -Dcourtwatch.demo-db-port=...}.
 */
public final class LocalDemoApplication {

    private static final Path DEMO_DIR = Path.of(System.getProperty("courtwatch.demo-dir", ".courtwatch-demo"));
    private static final int POSTGRES_PORT = Integer.getInteger("courtwatch.demo-db-port", 54329);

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
        System.setProperty("spring.datasource.url", postgres.getJdbcUrl("postgres", "postgres"));
        System.setProperty("spring.datasource.username", "postgres");
        System.setProperty("spring.datasource.password", "postgres");
        System.setProperty("courtwatch.upload-dir", DEMO_DIR.resolve("uploads").toString());
        System.setProperty("logging.level.io.zonky.test.db.postgres", "WARN");

        SpringApplication application = new SpringApplication(CourtWatchNycApplication.class);
        application.setAdditionalProfiles("demo");
        // One hook in a fixed order: stop the app first, then the database it is still using.
        application.setRegisterShutdownHook(false);
        ConfigurableApplicationContext context = application.run(args);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            context.close();
            try {
                postgres.close();
            } catch (IOException ignored) {
                // Shutting down anyway.
            }
        }));
    }
}
