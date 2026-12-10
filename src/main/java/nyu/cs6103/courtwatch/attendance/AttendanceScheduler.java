package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.Duration;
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
 * Finds sessions that are about to start or have ended and enqueues durable reminder and evaluation jobs. The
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

    /** The first check-in reminder goes out this long before the start; the second at the start. */
    static final Duration REMINDER_LEAD = Duration.ofMinutes(5);

    @Scheduled(fixedDelay = 60_000, initialDelay = 5_000)
    public void scheduledScan() {
        if (config.autoPoll()) {
            enqueueCheckInReminders();
            enqueueDueEvaluations();
        }
    }

    /**
     * One email shortly before a tracked session starts and one when check-in opens. The keys make each
     * reminder go out once; a session first seen after its start (confirmed late, or the server was
     * down) gets only the second one.
     */
    @Transactional
    public int enqueueCheckInReminders() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int enqueued = 0;
        for (AttendanceRepository.Upcoming session : attendance.notEndedStartingBy(now, now.plus(REMINDER_LEAD), zone)) {
            long id = session.sessionId();
            boolean added = session.started()
                    ? jobs.enqueue(BackgroundJob.NOTIFY_CHECK_IN_OPEN, "SESSION", id, "check-in-open:" + id)
                    : jobs.enqueue(BackgroundJob.NOTIFY_CHECK_IN_SOON, "SESSION", id, "check-in-soon:" + id);
            if (added) {
                enqueued++;
            }
        }
        if (enqueued > 0) {
            dispatcher.wakeAfterCommit();
        }
        return enqueued;
    }

    @Transactional
    public int enqueueDueEvaluations() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int enqueued = 0;
        for (long sessionId : attendance.dueForEvaluation(now, zone)) {
            if (jobs.enqueue(BackgroundJob.EVALUATE_ATTENDANCE, "SESSION", sessionId, "attendance:" + sessionId)) {
                enqueued++;
            }
        }
        if (enqueued > 0) {
            dispatcher.wakeAfterCommit();
        }
        return enqueued;
    }
}
