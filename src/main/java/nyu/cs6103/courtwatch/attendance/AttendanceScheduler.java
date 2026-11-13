package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.job.JobRepository;

/**
 * Finds sessions that have ended and enqueues one durable evaluation job per session. The
 * idempotency key means running this every minute never creates duplicate jobs.
 */
@Component
public class AttendanceScheduler {

    private final AttendanceRepository attendance;
    private final JobRepository jobs;
    private final JobDispatcher dispatcher;
    private final CourtWatchProperties.Jobs config;
    private final ZoneId zone;
    private final Clock clock;

    public AttendanceScheduler(AttendanceRepository attendance, JobRepository jobs, JobDispatcher dispatcher,
            CourtWatchProperties properties, ZoneId venueZone, Clock clock) {
        this.attendance = attendance;
        this.jobs = jobs;
        this.dispatcher = dispatcher;
        this.config = properties.jobs();
        this.zone = venueZone;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 5_000)
    public void scheduledScan() {
        if (config.autoPoll()) {
            enqueueDueEvaluations();
        }
    }

    @Transactional
    public int enqueueDueEvaluations() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int enqueued = 0;
        for (long sessionId : attendance.dueForEvaluation(now, zone)) {
            if (jobs.enqueue(BackgroundJob.EVALUATE_ATTENDANCE, "SESSION", sessionId, "attendance:" + sessionId, now)) {
                enqueued++;
            }
        }
        if (enqueued > 0) {
            dispatcher.wakeAfterCommit();
        }
        return enqueued;
    }
}
