package nyu.cs6103.courtwatch.job;

public record BackgroundJob(long id, String jobType, String aggregateType, long aggregateId, int attempts) {

    public static final String PROCESS_REPORT = "PROCESS_REPORT";
    public static final String EVALUATE_ATTENDANCE = "EVALUATE_ATTENDANCE";
    public static final String NOTIFY_WARNING_DECISION = "NOTIFY_WARNING_DECISION";
}
