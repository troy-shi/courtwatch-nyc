package nyu.cs6103.courtwatch.schedule;

import java.time.DayOfWeek;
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

    public record Grid(String venue, String venueName, LocalDate date, boolean published, OffsetDateTime publishedAt,
            List<Integer> courts, List<String> hours, List<Cell> cells) {
    }

    /** Per hour: how many courts are confirmed and how many were seen blank on the sheet. */
    public record HourSummary(String time, int booked, int seenFree) {
    }

    /** Average confirmed courts per hour on one weekday. */
    public record BusyHour(String time, double averageBooked) {
    }

    public record UsuallyBusy(DayOfWeek weekday, int sheets, int courtCount, List<BusyHour> hours) {
    }

    private record Key(int court, LocalTime time) {
    }

    private static final int HISTORY_WEEKS = 8;

    private final ScheduleRepository schedules;

    public GridService(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    public Grid build(Venue venue, LocalDate date) {
        List<Integer> courts = venue.courts();
        List<String> hours = venue.hours().stream().map(LocalTime::toString).toList();

        Optional<Schedule> schedule = schedules.findByDate(venue.id(), date);
        if (schedule.isEmpty()) {
            return new Grid(venue.slug(), venue.name(), date, false, null, courts, hours, List.of());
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
            for (LocalTime time : venue.hours()) {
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
        return new Grid(venue.slug(), venue.name(), date, true, schedule.get().publishedAt(), courts, hours, cells);
    }

    public static List<HourSummary> summarize(Grid grid) {
        return grid.hours().stream().map(time -> new HourSummary(time,
                (int) grid.cells().stream().filter(c -> c.time().equals(time) && c.state() == CellState.CONFIRMED).count(),
                (int) grid.cells().stream().filter(c -> c.time().equals(time) && c.state() == CellState.OBSERVED_BLANK).count()))
                .toList();
    }

    /**
     * How busy the weekday of {@code date} usually is, from the published sheets of the previous eight weeks.
     * Only finished days count, so today's half-filled sheet never lowers the average.
     */
    public UsuallyBusy usuallyBusy(Venue venue, LocalDate date, LocalDate today) {
        ScheduleRepository.WeekdayHistory history = schedules.weekdayHistory(venue.id(), date.getDayOfWeek().getValue(),
                date.minusWeeks(HISTORY_WEEKS), date.isAfter(today) ? today : date);
        List<BusyHour> hours = venue.hours().stream().map(time -> new BusyHour(time.toString(), history.sheets() == 0 ? 0
                : history.bookedByHour().getOrDefault(time, 0) / (double) history.sheets())).toList();
        return new UsuallyBusy(date.getDayOfWeek(), history.sheets(), venue.courtCount(), hours);
    }

    private Map<Key, Integer> counts(long scheduleId, String status) {
        Map<Key, Integer> result = new HashMap<>();
        schedules.reportCountsByStatus(scheduleId, status)
                .forEach(row -> result.put(new Key(row.court(), row.slotTime()), row.count()));
        return result;
    }
}
