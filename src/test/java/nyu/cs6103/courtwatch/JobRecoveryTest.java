package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;

@Import(JobRecoveryTest.FlakyHandlerConfig.class)
class JobRecoveryTest extends PostgresIntegrationTest {

    static final String ALWAYS_FAILS = "TEST_ALWAYS_FAILS";
    static final AtomicInteger failures = new AtomicInteger();

    @TestConfiguration
    static class FlakyHandlerConfig {
        @Bean
        JobHandler alwaysFailingHandler() {
            return new JobHandler() {
                @Override
                public Set<String> jobTypes() {
                    return Set.of(ALWAYS_FAILS);
                }

                @Override
                public void handle(BackgroundJob job) {
                    failures.incrementAndGet();
                    throw new IllegalStateException("simulated failure");
                }
            };
        }
    }

    @Autowired
    private JobRepository jobs;

    @Test
    void jobLeftRunningByACrashedProcessIsRecoveredAndFinished() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        long reportId = submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "09:00").reportId();

        // Simulate a process that claimed the job and died before finishing it.
        // Job leases use real time, not the frozen test clock.
        OffsetDateTime longAgo = OffsetDateTime.now().minusHours(1);
        jdbc.sql("UPDATE background_jobs SET status = 'RUNNING', claimed_at = :at, attempts = 1")
                .param("at", longAgo).update();
        assertThat(jobs.claim(10, OffsetDateTime.now())).isEmpty();

        drainJobs();

        assertThat(count("SELECT COUNT(*) FROM background_jobs WHERE job_type = 'PROCESS_REPORT' AND status = 'COMPLETED'"))
                .isEqualTo(1);
        assertThat(reportStatus(reportId)).isEqualTo("CONFIRMED");
    }

    @Test
    void failingJobIsRetriedThenMarkedFailedWithoutBlockingOtherWork() {
        failures.set(0);
        jobs.enqueue(ALWAYS_FAILS, "TEST", 1, "test-fail-1");
        // Enqueueing the same key again is a no-op.
        assertThat(jobs.enqueue(ALWAYS_FAILS, "TEST", 1, "test-fail-1")).isFalse();

        for (int attempt = 0; attempt < 3; attempt++) {
            // Make the retry due immediately instead of waiting for the backoff delay.
            jdbc.sql("UPDATE background_jobs SET available_at = now() - interval '1 second' WHERE status = 'PENDING'")
                    .update();
            drainJobs();
        }

        assertThat(failures.get()).isEqualTo(3);
        assertThat(jdbc.sql("SELECT status FROM background_jobs").query(String.class).single()).isEqualTo("FAILED");
        assertThat(jdbc.sql("SELECT last_error FROM background_jobs").query(String.class).single())
                .contains("simulated failure");
    }

    @Test
    void concurrentClaimsNeverReturnTheSameJob() throws Exception {
        for (int i = 0; i < 20; i++) {
            jobs.enqueue("TEST_NOOP", "TEST", i, "noop-" + i);
        }
        OffsetDateTime now = OffsetDateTime.now().plusSeconds(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<java.util.List<BackgroundJob>>>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> jobs.claim(10, now)));
            }
            java.util.Set<Long> ids = new java.util.HashSet<>();
            int total = 0;
            for (var future : futures) {
                for (BackgroundJob job : future.get()) {
                    ids.add(job.id());
                    total++;
                }
            }
            assertThat(total).isEqualTo(20);
            assertThat(ids).hasSize(20);
        } finally {
            pool.shutdownNow();
        }
    }
}
