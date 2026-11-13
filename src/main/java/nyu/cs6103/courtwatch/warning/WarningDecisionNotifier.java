package nyu.cs6103.courtwatch.warning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;

/**
 * Placeholder delivery channel: the prototype sends no email, so it logs the notification. The
 * job row still proves the notification was scheduled atomically with the decision.
 */
@Component
public class WarningDecisionNotifier implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(WarningDecisionNotifier.class);

    @Override
    public String jobType() {
        return BackgroundJob.NOTIFY_WARNING_DECISION;
    }

    @Override
    public void handle(BackgroundJob job) {
        log.info("Notification: decision recorded for warning id={}", job.aggregateId());
    }
}
