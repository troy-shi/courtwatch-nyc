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
     */
    public boolean enqueue(String jobType, String aggregateType, long aggregateId, String idempotencyKey,
            OffsetDateTime availableAt) {
        return jdbc.sql("""
                INSERT INTO background_jobs (job_type, aggregate_type, aggregate_id, idempotency_key, available_at, created_at)
                VALUES (:type, :aggregateType, :aggregateId, :key, :availableAt, :availableAt)
                ON CONFLICT (idempotency_key) DO NOTHING
                """)
                .param("type", jobType)
                .param("aggregateType", aggregateType)
                .param("aggregateId", aggregateId)
                .param("key", idempotencyKey)
                .param("availableAt", availableAt)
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

    public void retryOrFail(long id, int attempts, int maxAttempts, String error, OffsetDateTime retryAt) {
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

    public int countPending() {
        return jdbc.sql("SELECT COUNT(*) FROM background_jobs WHERE status IN ('PENDING', 'RUNNING')")
                .query(Integer.class)
                .single();
    }
}
