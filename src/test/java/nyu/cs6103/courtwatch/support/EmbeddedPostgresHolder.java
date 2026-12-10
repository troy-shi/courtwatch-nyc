package nyu.cs6103.courtwatch.support;

import java.io.IOException;
import java.io.UncheckedIOException;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * One real PostgreSQL server per test JVM. Tests need PostgreSQL itself (partial unique indexes,
 * row locks, SKIP LOCKED), so an in-memory substitute would not prove the concurrency rules.
 */
public final class EmbeddedPostgresHolder {

    private static EmbeddedPostgres instance;

    private EmbeddedPostgresHolder() {
    }

    public static synchronized EmbeddedPostgres get() {
        if (instance == null) {
            try {
                instance = EmbeddedPostgres.builder().start();
            } catch (IOException exception) {
                throw new UncheckedIOException("Could not start embedded PostgreSQL", exception);
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    instance.close();
                } catch (IOException ignored) {
                    // The process is exiting anyway.
                }
            }));
        }
        return instance;
    }

    public static String jdbcUrl() {
        return get().getJdbcUrl("postgres", "postgres");
    }
}
