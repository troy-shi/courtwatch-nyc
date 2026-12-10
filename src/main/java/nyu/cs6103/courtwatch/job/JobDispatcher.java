package nyu.cs6103.courtwatch.job;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.web.RequestIdFilter;

/**
 * Moves durable jobs from the database into the bounded executor. It claims only as many rows
 * as the executor can accept, so claimed work never waits in an unbounded in-memory queue.
 */
@Component
public class JobDispatcher {

    private static final Logger log = LoggerFactory.getLogger(JobDispatcher.class);

    private final JobRepository jobs;
    private final EvidenceExecutor executor;
    private final Map<String, JobHandler> handlers;
    private final CourtWatchProperties.Jobs config;
    /** Leases and retries run on real time; only business rules use the adjustable clock. */
    private final Clock clock = Clock.systemUTC();
    private final ReentrantLock pollLock = new ReentrantLock();
    private final Set<Future<?>> inFlight = ConcurrentHashMap.newKeySet();

    public JobDispatcher(JobRepository jobs, EvidenceExecutor executor, List<JobHandler> handlers,
            CourtWatchProperties properties) {
        this.jobs = jobs;
        this.executor = executor;
        this.handlers = handlers.stream()
                .flatMap(handler -> handler.jobTypes().stream().map(type -> Map.entry(type, handler)))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        this.config = properties.jobs();
    }

    @Scheduled(fixedDelayString = "${courtwatch.jobs.poll-millis:1000}", initialDelay = 2000)
    public void scheduledPoll() {
        if (config.autoPoll()) {
            pollOnce();
        }
    }

    /** Lets a request start processing right after its transaction commits instead of waiting for the next poll. */
    public void wakeAfterCommit() {
        if (!config.autoPoll()) {
            return;
        }
        Runnable wake = () -> {
            Thread thread = new Thread(this::pollOnce, "job-wake");
            thread.setDaemon(true);
            thread.start();
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    wake.run();
                }
            });
        } else {
            wake.run();
        }
    }

    /** Returns the number of jobs handed to the executor. Only one poll runs at a time. */
    public int pollOnce() {
        if (!pollLock.tryLock()) {
            return 0;
        }
        try {
            OffsetDateTime now = OffsetDateTime.now(clock);
            OffsetDateTime leaseCutoff = now.minusSeconds(config.leaseSeconds());
            for (BackgroundJob abandoned : jobs.failStale(leaseCutoff, config.maxAttempts())) {
                log.warn("Job id={} type={} gave up after {} attempts whose worker never finished", abandoned.id(),
                        abandoned.jobType(), abandoned.attempts());
                finalFailure(abandoned);
            }
            int recovered = jobs.requeueStale(leaseCutoff);
            if (recovered > 0) {
                log.info("Requeued {} job(s) whose lease expired", recovered);
            }
            List<BackgroundJob> claimed = jobs.claim(executor.availableCapacity(), now);
            int submitted = 0;
            for (BackgroundJob job : claimed) {
                try {
                    Future<?> future = executor.submit(() -> run(job));
                    inFlight.add(future);
                    submitted++;
                } catch (RejectedExecutionException full) {
                    jobs.release(job.id());
                }
            }
            inFlight.removeIf(Future::isDone);
            return submitted;
        } finally {
            pollLock.unlock();
        }
    }

    /** Test and demo helper: keep polling until no claimable work is left and workers are idle. */
    public void drain(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            int submitted = pollOnce();
            awaitInFlight(deadline);
            if (submitted == 0 && inFlight.isEmpty()) {
                return;
            }
        }
        throw new IllegalStateException("Jobs did not drain within " + timeout);
    }

    private void awaitInFlight(long deadline) {
        for (Future<?> future : Set.copyOf(inFlight)) {
            try {
                future.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException ignored) {
                // Failures are recorded on the job row by run().
            }
            inFlight.remove(future);
        }
    }

    private void run(BackgroundJob job) {
        JobHandler handler = handlers.get(job.jobType());
        MDC.put(RequestIdFilter.MDC_KEY, "job-" + job.id());
        try {
            if (handler == null) {
                throw new IllegalStateException("No handler for job type " + job.jobType());
            }
            handler.handle(job);
            jobs.complete(job.id(), OffsetDateTime.now(clock));
            log.debug("Completed job id={} type={} aggregateId={}", job.id(), job.jobType(), job.aggregateId());
        } catch (Exception | Error failure) {
            // Errors such as OutOfMemoryError are recorded too, so the row never stays RUNNING.
            log.warn("Job id={} type={} aggregateId={} attempt={} failed: {}", job.id(), job.jobType(),
                    job.aggregateId(), job.attempts(), failure.toString());
            OffsetDateTime retryAt = OffsetDateTime.now(clock).plusSeconds(config.retryDelaySeconds() * job.attempts());
            if (jobs.retryOrFail(job.id(), job.attempts(), config.maxAttempts(), failure.toString(), retryAt)) {
                finalFailure(job);
            }
        } finally {
            MDC.remove(RequestIdFilter.MDC_KEY);
        }
    }

    private void finalFailure(BackgroundJob job) {
        JobHandler handler = handlers.get(job.jobType());
        if (handler == null) {
            return;
        }
        try {
            handler.onFinalFailure(job);
        } catch (RuntimeException exception) {
            log.error("Final-failure step for job id={} type={} failed: {}", job.id(), job.jobType(), exception.toString());
        }
    }
}
