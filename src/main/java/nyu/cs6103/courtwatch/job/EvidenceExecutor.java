package nyu.cs6103.courtwatch.job;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import nyu.cs6103.courtwatch.config.CourtWatchProperties;

/**
 * Bounded worker pool for evidence processing and other background jobs. A fixed number of
 * threads and a fixed-size queue cap memory and CPU use; when both are full, submissions are
 * rejected instead of queuing without limit. The durable job table, not this queue, is what
 * keeps work from being lost.
 */
@Component
public class EvidenceExecutor {

    private final ThreadPoolExecutor pool;
    private final ArrayBlockingQueue<Runnable> queue;

    public EvidenceExecutor(CourtWatchProperties properties) {
        CourtWatchProperties.EvidenceExecutor config = properties.evidenceExecutor();
        this.queue = new ArrayBlockingQueue<>(config.queueCapacity());
        AtomicInteger counter = new AtomicInteger();
        ThreadFactory threads = runnable -> {
            Thread thread = new Thread(runnable, "evidence-worker-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        this.pool = new ThreadPoolExecutor(config.workers(), config.workers(), 0, TimeUnit.MILLISECONDS, queue,
                threads, new ThreadPoolExecutor.AbortPolicy());
    }

    /** Free slots: idle workers plus empty queue positions. */
    public int availableCapacity() {
        int idleWorkers = Math.max(0, pool.getMaximumPoolSize() - pool.getActiveCount());
        return queue.remainingCapacity() + idleWorkers;
    }

    public boolean hasCapacity() {
        return queue.remainingCapacity() > 0;
    }

    /** Throws RejectedExecutionException when the pool and queue are both full. */
    public Future<?> submit(Runnable task) {
        return pool.submit(task);
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        pool.shutdown();
        pool.awaitTermination(10, TimeUnit.SECONDS);
    }
}
