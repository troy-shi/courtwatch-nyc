package nyu.cs6103.courtwatch.job;

import java.util.Set;

/**
 * Handlers must be idempotent: a job can run again after a crash between doing the work and
 * marking the job complete.
 */
public interface JobHandler {

    /** The job types this handler runs; each type belongs to exactly one handler. */
    Set<String> jobTypes();

    void handle(BackgroundJob job) throws Exception;
}
