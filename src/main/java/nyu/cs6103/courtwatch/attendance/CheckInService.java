package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Location check-in by each player's own account. A check-in counts only strictly after the
 * session starts and before it ends, measured by server receipt time.
 */
@Service
public class CheckInService {

    public record CheckInResult(boolean accepted, boolean alreadyCheckedIn, String reason) {
    }

    private final AttendanceRepository attendance;
    private final AuditRepository audit;
    private final VenueRepository venues;
    private final ZoneId zone;
    private final Clock clock;

    public CheckInService(AttendanceRepository attendance, AuditRepository audit, VenueRepository venues, ZoneId venueZone,
            Clock clock) {
        this.attendance = attendance;
        this.audit = audit;
        this.venues = venues;
        this.zone = venueZone;
        this.clock = clock;
    }

    @Transactional
    public CheckInResult checkIn(long accountId, long sessionId, Double latitude, Double longitude) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        AttendanceRepository.SessionInfo session = attendance.findSession(sessionId)
                .orElseThrow(() -> ApiException.notFound("Session not found."));
        if (!attendance.isParticipant(sessionId, accountId)) {
            throw ApiException.forbidden("You are not listed as a player in this session.");
        }
        if (!session.active()) {
            throw new ConflictException("This session was cancelled or revoked.");
        }
        if (!session.attendanceTracked()) {
            throw new ConflictException("This session needs no check-in: it was confirmed after it started, or not every player has an account.");
        }

        Venue venue = venues.require(session.venueId());
        ZonedDateTime start = ZonedDateTime.of(session.date(), session.startTime(), zone);
        ZonedDateTime end = start.plusHours(session.durationHours());
        String reason = null;
        if (!now.toInstant().isAfter(start.toInstant())) {
            reason = "Check-in opens after the session starts.";
        } else if (!now.toInstant().isBefore(end.toInstant())) {
            reason = "The session has already ended.";
        } else if (latitude == null || longitude == null) {
            reason = "Current location is required.";
        } else if (!venue.isInside(latitude, longitude)) {
            reason = "Your location is outside the " + venue.name() + " area.";
        }

        if (reason != null) {
            attendance.insertRejected(sessionId, accountId, latitude, longitude, reason, now);
            return new CheckInResult(false, false, reason);
        }
        Optional<Long> inserted = attendance.insertAccepted(sessionId, accountId, latitude, longitude, now);
        if (inserted.isEmpty()) {
            return new CheckInResult(true, true, null);
        }
        audit.record(accountId, "CHECK_IN_ACCEPTED", "SESSION", sessionId, null, now);
        return new CheckInResult(true, false, null);
    }
}
