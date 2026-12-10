package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.job.EvidenceExecutor;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/**
 * The proposal's backpressure rule: while the bounded photo pool and its queue are full, an upload is told to retry
 * instead of queuing without limit. A one-worker, one-slot pool in a Spring context of its own means no other test's
 * photo work can free a slot at the wrong moment.
 */
@TestPropertySource(properties = { "courtwatch.evidence-executor.workers=1", "courtwatch.evidence-executor.queue-capacity=1" })
class BackpressureTest extends PostgresIntegrationTest {

    @Autowired
    private EvidenceExecutor executor;

    @Test
    void uploadsAreToldToRetryWhileThePhotoQueueIsFullAndAcceptedOnceThereIsRoom() {
        publishDay(admin());
        Account avery = player("Avery Test", "TEST-1001");
        CountDownLatch release = new CountDownLatch(1);
        try {
            while (executor.hasCapacity()) {
                executor.submit(() -> {
                    try {
                        release.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            assertThatThrownBy(() -> submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "10:00"))
                    .isInstanceOfSatisfying(RetryLaterException.class, retry -> {
                        assertThat(retry.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                        assertThat(retry.retryAfterSeconds()).isPositive();
                    });
            assertThat(count("SELECT COUNT(*) FROM reports")).isZero();
        } finally {
            release.countDown();
        }

        waitUntil(executor::hasCapacity);
        assertThat(submitMatchingSingles(avery, guest("Guest", "GUEST-1"), 1, "10:00").status())
                .isEqualTo(Report.Status.PENDING_PROCESSING);
    }
}
