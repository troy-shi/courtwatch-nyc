package nyu.cs6103.courtwatch.sse;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Pages are told about a change only after the transaction that made it commits, so a browser
 * never refetches and sees data that is later rolled back.
 */
@Component
public class ScheduleEvents {

    private final SseRegistry registry;

    public ScheduleEvents(SseRegistry registry) {
        this.registry = registry;
    }

    public void publishAfterCommit(LocalDate date, String reason) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    registry.broadcast(date, reason);
                }
            });
        } else {
            registry.broadcast(date, reason);
        }
    }
}
