package nyu.cs6103.courtwatch.job;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JobRepository {

    private final JdbcClient jdbc;

    public JobRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Called inside the business transaction that creates the work, so the job exists exactly
     * when the change it belongs to commits. The idempotency key makes repeated enqueues no-ops.
     * Queue times are real database time, never the adjustable demo clock, so moving that clock
     * cannot strand a job or make a running one look abandoned.
     */
    public boolean enqueue(String jobType, String aggregateType, long aggregateId, String idempotencyKey) {
        return jdbc.sql("""
                INSERT INTO background_jobs (job_type, aggregate_type, aggregate_id, idempotency_key, available_at, created_at)
                VALUES (:type, :aggregateType, :aggregateId, :key, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                ON CONFLICT (idempotency_key) DO NOTHING
                """)
                .param("type", jobType)
                .param("aggregateType", aggregateType)
                .param("aggregateId", aggregateId)
                .param("key", idempotencyKey)
                .update() == 1;
    }

    /**
     * FOR UPDATE SKIP LOCKED lets several pollers claim different rows without waiting on each
     * other or ever claiming the same row twice.
     */
    public List<BackgroundJob> claim(int limit, OffsetDateTime now) {
        if (limit <= 0) {
            return List.of();
        }
        return jdbc.sql("""
                UPDATE background_jobs SET status = 'RUNNING', claimed_at = :now, attempts = attempts + 1
                WHERE id IN (
                    SELECT id FROM background_jobs
                    WHERE status = 'PENDING' AND available_at <= :now
                    ORDER BY available_at, id
                    LIMIT :limit
                    FOR UPDATE SKIP LOCKED)
                RETURNING id, job_type, aggregate_type, aggregate_id, attempts
                """)
                .param("now", now)
                .param("limit", limit)
                .query((rs, row) -> new BackgroundJob(
                        rs.getLong("id"),
                        rs.getString("job_type"),
                        rs.getString("aggregate_type"),
                        rs.getLong("aggregate_id"),
                        rs.getInt("attempts")))
                .list();
    }

    public void complete(long id, OffsetDateTime now) {
        jdbc.sql("UPDATE background_jobs SET status = 'COMPLETED', completed_at = :now, last_error = NULL WHERE id = :id")
                .param("id", id)
                .param("now", now)
                .update();
    }

    /** @return true when the job used its last attempt and is now FAILED */
    public boolean retryOrFail(long id, int attempts, int maxAttempts, String error, OffsetDateTime retryAt) {
        jdbc.sql("""
                UPDATE background_jobs
                SET status = CASE WHEN :attempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END,
                    available_at = :retryAt, claimed_at = NULL, last_error = :error
                WHERE id = :id
                """)
                .param("id", id)
                .param("attempts", attempts)
                .param("maxAttempts", maxAttempts)
                .param("retryAt", retryAt)
                .param("error", error == null ? null : error.substring(0, Math.min(error.length(), 1000)))
                .update();
        return attempts >= maxAttempts;
    }

    /** Puts a claimed job back without counting the attempt, e.g. when the executor is full. */
    public void release(long id) {
        jdbc.sql("""
                UPDATE background_jobs SET status = 'PENDING', claimed_at = NULL, attempts = GREATEST(attempts - 1, 0)
                WHERE id = :id AND status = 'RUNNING'
                """)
                .param("id", id)
                .update();
    }

    /**
     * A RUNNING row whose lease expired on its last attempt is given up: a job that keeps killing
     * its worker (for example by exhausting memory) must not be retried forever.
     */
    public List<BackgroundJob> failStale(OffsetDateTime leaseExpiredBefore, int maxAttempts) {
        return jdbc.sql("""
                UPDATE background_jobs SET status = 'FAILED', claimed_at = NULL,
                    last_error = COALESCE(last_error, 'Worker stopped before finishing (lease expired)')
                WHERE status = 'RUNNING' AND claimed_at < :cutoff AND attempts >= :maxAttempts
                RETURNING id, job_type, aggregate_type, aggregate_id, attempts
                """)
                .param("cutoff", leaseExpiredBefore)
                .param("maxAttempts", maxAttempts)
                .query((rs, row) -> new BackgroundJob(
                        rs.getLong("id"),
                        rs.getString("job_type"),
                        rs.getString("aggregate_type"),
                        rs.getLong("aggregate_id"),
                        rs.getInt("attempts")))
                .list();
    }

    /**
     * Restart recovery: a RUNNING row whose lease expired belonged to a process that died, so
     * it becomes claimable again.
     */
    public int requeueStale(OffsetDateTime leaseExpiredBefore) {
        return jdbc.sql("""
                UPDATE background_jobs SET status = 'PENDING', claimed_at = NULL
                WHERE status = 'RUNNING' AND claimed_at < :cutoff
                """)
                .param("cutoff", leaseExpiredBefore)
                .update();
    }

    public boolean wasDelivered(long jobId, String recipient) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM notification_deliveries WHERE job_id = :id AND recipient = :to)")
                .param("id", jobId)
                .param("to", recipient)
                .query(Boolean.class)
                .single();
    }

    public void recordDelivery(long jobId, String recipient) {
        jdbc.sql("""
                INSERT INTO notification_deliveries (job_id, recipient) VALUES (:id, :to)
                ON CONFLICT DO NOTHING
                """)
                .param("id", jobId)
                .param("to", recipient)
                .update();
    }

    public int countPending() {
        return jdbc.sql("SELECT COUNT(*) FROM background_jobs WHERE status IN ('PENDING', 'RUNNING')")
                .query(Integer.class)
                .single();
    }
}
