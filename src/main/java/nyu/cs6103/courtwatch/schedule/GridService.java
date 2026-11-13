package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

/**
 * Builds the public grid. It deliberately exposes no names, permits, locations, or evidence.
 */
@Service
public class GridService {

    public enum CellState { CONFIRMED, CONFLICT, OBSERVED_BLANK, UNKNOWN }

    public record Cell(int court, String time, CellState state, String playType, OffsetDateTime observedAt,
            int pendingReports, int conflictingReports) {
    }

    public record Grid(LocalDate date, boolean published, OffsetDateTime publishedAt, List<Integer> courts,
            List<String> hours, List<Cell> cells) {
    }

    private record Key(int court, LocalTime time) {
    }

    private final ScheduleRepository schedules;
    private final Venue venue;

    public GridService(ScheduleRepository schedules, Venue venue) {
        this.schedules = schedules;
        this.venue = venue;
    }

    public Grid build(LocalDate date) {
        List<Integer> courts = new ArrayList<>();
        for (int court = 1; court <= Venue.COURT_COUNT; court++) {
            courts.add(court);
        }
        List<String> hours = new ArrayList<>();
        for (LocalTime time = Venue.OPENS; time.isBefore(Venue.CLOSES); time = time.plusHours(1)) {
            hours.add(time.toString());
        }

        Optional<Schedule> schedule = schedules.findByDate(venue.name(), date);
        if (schedule.isEmpty()) {
            return new Grid(date, false, null, courts, hours, List.of());
        }
        long scheduleId = schedule.get().id();

        Map<Key, ScheduleRepository.ConfirmedSlotRow> confirmed = new HashMap<>();
        schedules.confirmedSlots(scheduleId).forEach(row -> confirmed.put(new Key(row.court(), row.slotTime()), row));
        Map<Key, OffsetDateTime> blanks = new HashMap<>();
        schedules.latestBlankObservations(scheduleId)
                .forEach(row -> blanks.put(new Key(row.court(), row.slotTime()), row.observedAt()));
        Map<Key, Integer> pending = counts(scheduleId, "PENDING_PROCESSING");
        counts(scheduleId, "PENDING_REVIEW").forEach((key, count) -> pending.merge(key, count, Integer::sum));
        Map<Key, Integer> conflicts = counts(scheduleId, "CONFLICT");

        List<Cell> cells = new ArrayList<>();
        for (int court : courts) {
            for (LocalTime time = Venue.OPENS; time.isBefore(Venue.CLOSES); time = time.plusHours(1)) {
                Key key = new Key(court, time);
                ScheduleRepository.ConfirmedSlotRow slot = confirmed.get(key);
                OffsetDateTime blankAt = blanks.get(key);
                int pendingCount = pending.getOrDefault(key, 0);
                int conflictCount = conflicts.getOrDefault(key, 0);
                CellState state;
                String playType = null;
                OffsetDateTime observedAt;
                if (slot != null) {
                    playType = slot.playType();
                    // A blank row observed after the confirmation contradicts it.
                    boolean contradicted = blankAt != null && blankAt.isAfter(slot.confirmedAt());
                    state = contradicted ? CellState.CONFLICT : CellState.CONFIRMED;
                    observedAt = contradicted ? blankAt : slot.confirmedAt();
                } else if (blankAt != null) {
                    state = CellState.OBSERVED_BLANK;
                    observedAt = blankAt;
                } else {
                    // Missing uploads never imply availability.
                    state = CellState.UNKNOWN;
                    observedAt = null;
                }
                cells.add(new Cell(court, time.toString(), state, playType, observedAt, pendingCount, conflictCount));
            }
        }
        return new Grid(date, true, schedule.get().publishedAt(), courts, hours, cells);
    }

    private Map<Key, Integer> counts(long scheduleId, String status) {
        Map<Key, Integer> result = new HashMap<>();
        schedules.reportCountsByStatus(scheduleId, status)
                .forEach(row -> result.put(new Key(row.court(), row.slotTime()), row.count()));
        return result;
    }
}
