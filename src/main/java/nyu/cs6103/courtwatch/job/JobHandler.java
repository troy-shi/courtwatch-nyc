package nyu.cs6103.courtwatch.job;

/**
 * Handlers must be idempotent: a job can run again after a crash between doing the work and
 * marking the job complete.
 */
public interface JobHandler {

    String jobType();

    void handle(BackgroundJob job) throws Exception;
}
