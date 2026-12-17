package nyu.cs6103.courtwatch.schedule;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

@Service
public class ScheduleService {

    private final ScheduleRepository schedules;
    private final VenueRepository venues;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final Clock clock;

    public ScheduleService(ScheduleRepository schedules, VenueRepository venues, AuditRepository audit,
            ScheduleEvents events, Clock clock) {
        this.schedules = schedules;
        this.venues = venues;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** The public pages show only today's sheet, because these courts are booked on the day, at the courts. */
    public void requireToday(LocalDate date) {
        if (!date.equals(today())) {
            throw ApiException.badRequest("Only today's sheet is shown: these courts are booked on the day, at the courts.");
        }
    }

    /** Time of day on the server clock (the demo test clock when one is set), to the minute. */
    public LocalTime now() {
        return LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
    }

    @Transactional
    public Schedule publish(long venueId, LocalDate date, long adminId) {
        Venue venue = venues.require(venueId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (venue.hidden()) {
            throw new ConflictException(venue.name() + " is hidden from players. Show it again before publishing a sheet.");
        }
        if (date.isBefore(today())) {
            throw ApiException.badRequest("A past date cannot be published.");
        }
        long id = schedules.insert(venue.id(), date, adminId, now)
                .orElseThrow(() -> new ConflictException(venue.name() + " is already published for " + date + "."));
        audit.record(adminId, "SCHEDULE_PUBLISHED", "SCHEDULE", id, venue.name() + " " + date, now);
        events.publishAfterCommit(date, "published");
        return new Schedule(id, venue.id(), date, adminId, now);
    }

    /**
     * A court hour someone else already holds is not offered again: the report is refused at once. Two reports sent
     * at the same moment can still both pass here; the unique slot key then lets only one of them be confirmed.
     */
    public void requireFree(Schedule schedule, int court, LocalTime start, int hours) {
        List<LocalTime> covered = IntStream.range(0, hours).mapToObj(start::plusHours).toList();
        if (schedules.anyBooked(schedule.id(), court, covered)) {
            throw new ConflictException("Court " + court + " at " + start + " is already booked. Choose another court or time.");
        }
    }

    public Schedule requirePublished(Venue venue, LocalDate date) {
        return schedules.findByDate(venue.id(), date).orElseThrow(() -> new ConflictException(
                "The " + venue.name() + " sheet for " + date + " has not been published yet."));
    }
}
