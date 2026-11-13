package nyu.cs6103.courtwatch.schedule;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

@Service
public class ScheduleService {

    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final Venue venue;
    private final Clock clock;

    public ScheduleService(ScheduleRepository schedules, AuditRepository audit, ScheduleEvents events,
            Venue venue, Clock clock) {
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.venue = venue;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    @Transactional
    public Schedule publish(LocalDate date, long adminId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (date.isBefore(today())) {
            throw ApiException.badRequest("A past date cannot be published.");
        }
        long id = schedules.insert(venue.name(), date, adminId, now)
                .orElseThrow(() -> new ConflictException("That date is already published."));
        audit.record(adminId, "SCHEDULE_PUBLISHED", "SCHEDULE", id, date.toString(), now);
        events.publishAfterCommit(date, "published");
        return new Schedule(id, venue.name(), date, adminId, now);
    }

    public Schedule requirePublished(LocalDate date) {
        return schedules.findByDate(venue.name(), date)
                .orElseThrow(() -> new ConflictException("The sheet for " + date + " has not been published yet."));
    }
}
