package nyu.cs6103.courtwatch.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class VenueHoursTest {

    private static Venue venue(String opens, String closes) {
        return new Venue(1, "v", "V", "addr", "", 40.7, -73.9, 250, 6, LocalTime.parse(opens), LocalTime.parse(closes), null, false);
    }

    @Test
    void usualClosingTimeKeepsEightPmEnd() {
        Venue venue = venue("07:00", "20:00");
        assertThat(venue.endHour()).isEqualTo(20);
        assertThat(venue.hours()).hasSize(13);
        assertThat(venue.isValidSession(LocalTime.of(19, 0), 1)).isTrue();
        assertThat(venue.isValidSession(LocalTime.of(19, 0), 2)).isFalse();
    }

    @Test
    void untilMidnightListsEveryHourThroughTheLastOneEndingAtMidnight() {
        Venue venue = venue("07:00", "23:59:59.999999");
        assertThat(venue.endHour()).isEqualTo(24);
        List<LocalTime> hours = venue.hours();
        assertThat(hours).hasSize(17);
        assertThat(hours.get(0)).isEqualTo(LocalTime.of(7, 0));
        assertThat(hours.get(hours.size() - 1)).isEqualTo(LocalTime.of(23, 0));
        assertThat(venue.isValidSession(LocalTime.of(23, 0), 1)).isTrue();
        assertThat(venue.isValidSession(LocalTime.of(23, 0), 2)).isFalse();
        assertThat(venue.isValidSession(LocalTime.of(22, 0), 2)).isTrue();
        assertThat(venue.isValidSession(LocalTime.of(6, 0), 1)).isFalse();
        assertThat(venue.closingLabel()).isEqualTo("24:00");
    }

    @Test
    void aClosingTimeOffTheHourRoundsDownSoNoSessionRunsPastClosing() {
        Venue venue = venue("07:00", "23:30");
        assertThat(venue.endHour()).isEqualTo(23);
        assertThat(venue.isValidSession(LocalTime.of(22, 0), 1)).isTrue();
        assertThat(venue.isValidSession(LocalTime.of(23, 0), 1)).isFalse();
    }

    @Test
    void aSessionEndingAtMidnightHasNotEndedBeforeMidnight() {
        assertThat(Venue.hasEnded(LocalTime.of(23, 0), 1, LocalTime.of(23, 59))).isFalse();
        assertThat(Venue.hasEnded(LocalTime.of(22, 0), 2, LocalTime.of(23, 30))).isFalse();
        assertThat(Venue.hasEnded(LocalTime.of(9, 0), 1, LocalTime.of(10, 0))).isTrue();
        assertThat(Venue.hasEnded(LocalTime.of(9, 0), 1, LocalTime.of(9, 59))).isFalse();
    }
}
