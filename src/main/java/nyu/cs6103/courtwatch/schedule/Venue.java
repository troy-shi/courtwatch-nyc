package nyu.cs6103.courtwatch.schedule;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One tennis venue: its courts, opening hours, and the circular area players must be inside to
 * report or check in. Sessions are whole hours between opening and closing time. A hidden venue is
 * kept with its history but is not shown to players.
 */
public record Venue(long id, String slug, String name, String address, String description, double latitude,
        double longitude, int radiusMeters, int courtCount, LocalTime opens, LocalTime closes, String coverImage,
        boolean hidden) {

    private static final double EARTH_RADIUS_METERS = 6_371_000;

    public boolean isValidCourt(int court) {
        return court >= 1 && court <= courtCount;
    }

    /**
     * Last full hour the venue is open, as an exclusive end. "Until midnight" is stored as
     * 23:59:59.999999 and counts as 24, so the last session can run 23:00–24:00. Any other closing
     * time rounds down to the hour, so no session runs past closing.
     */
    public int endHour() {
        return closes.isAfter(LocalTime.of(23, 59)) ? 24 : closes.getHour();
    }

    /** Closing time for people to read: 24:00 for midnight. */
    public String closingLabel() {
        return String.format("%02d:00", endHour());
    }

    /**
     * Whether a session has ended by {@code now}. Compared in minutes since midnight, because a
     * session ending at 24:00 would wrap round to 00:00 as a LocalTime.
     */
    public static boolean hasEnded(LocalTime start, int durationHours, LocalTime now) {
        return (start.getHour() + durationHours) * 60 <= now.getHour() * 60 + now.getMinute();
    }

    /** A session must start on the hour, not before opening, and end no later than closing time. */
    public boolean isValidSession(LocalTime start, int durationHours) {
        return start.getMinute() == 0 && start.getSecond() == 0 && start.getNano() == 0
                && !start.isBefore(opens)
                && durationHours > 0
                && start.getHour() + durationHours <= endHour();
    }

    public List<Integer> courts() {
        List<Integer> courts = new ArrayList<>();
        for (int court = 1; court <= courtCount; court++) {
            courts.add(court);
        }
        return courts;
    }

    public List<LocalTime> hours() {
        List<LocalTime> hours = new ArrayList<>();
        for (int hour = opens.getHour(); hour < endHour(); hour++) {
            hours.add(LocalTime.of(hour, 0));
        }
        return hours;
    }

    public double distanceMeters(double lat, double lon) {
        double lat1 = Math.toRadians(latitude);
        double lat2 = Math.toRadians(lat);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(lon - longitude);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    public boolean isInside(double lat, double lon) {
        return distanceMeters(lat, lon) <= radiusMeters;
    }
}
