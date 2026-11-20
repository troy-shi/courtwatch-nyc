package nyu.cs6103.courtwatch.schedule;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One tennis venue: its courts, opening hours, and the circular area players must be inside to
 * report or check in. Sessions are whole hours between opening and closing time.
 */
public record Venue(long id, String slug, String name, String address, String description, double latitude,
        double longitude, int radiusMeters, int courtCount, LocalTime opens, LocalTime closes, String coverImage) {

    private static final double EARTH_RADIUS_METERS = 6_371_000;

    public boolean isValidCourt(int court) {
        return court >= 1 && court <= courtCount;
    }

    /** A session must start on the hour, not before opening, and end no later than closing time. */
    public boolean isValidSession(LocalTime start, int durationHours) {
        return start.getMinute() == 0 && start.getSecond() == 0 && start.getNano() == 0
                && !start.isBefore(opens)
                && !start.plusHours(durationHours).isAfter(closes)
                && start.plusHours(durationHours).isAfter(start);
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
        for (LocalTime time = opens; time.isBefore(closes); time = time.plusHours(1)) {
            hours.add(time);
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
