package nyu.cs6103.courtwatch.job;

public record BackgroundJob(long id, String jobType, String aggregateType, long aggregateId, int attempts) {

    public static final String PROCESS_REPORT = "PROCESS_REPORT";
    public static final String EVALUATE_ATTENDANCE = "EVALUATE_ATTENDANCE";
    public static final String NOTIFY_WARNING_DECISION = "NOTIFY_WARNING_DECISION";
    public static final String NOTIFY_SESSION_CONFIRMED = "NOTIFY_SESSION_CONFIRMED";
    public static final String NOTIFY_SESSION_CANCELLED = "NOTIFY_SESSION_CANCELLED";
    public static final String NOTIFY_SESSION_REVOKED = "NOTIFY_SESSION_REVOKED";
    public static final String NOTIFY_SESSION_MOVED = "NOTIFY_SESSION_MOVED";
    public static final String NOTIFY_CHECK_IN_SOON = "NOTIFY_CHECK_IN_SOON";
    public static final String NOTIFY_CHECK_IN_OPEN = "NOTIFY_CHECK_IN_OPEN";
}
