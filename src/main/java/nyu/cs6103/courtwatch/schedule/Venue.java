package nyu.cs6103.courtwatch.schedule;

import java.time.LocalTime;

import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;

/**
 * Fixed venue rules: six courts, hourly slots from 7 a.m. to 8 p.m., and a circular geofence.
 */
@Component
public class Venue {

    public static final int COURT_COUNT = 6;
    public static final LocalTime OPENS = LocalTime.of(7, 0);
    public static final LocalTime CLOSES = LocalTime.of(20, 0);

    private static final double EARTH_RADIUS_METERS = 6_371_000;

    private final CourtWatchProperties.Venue config;

    public Venue(CourtWatchProperties properties) {
        this.config = properties.venue();
    }

    public String name() {
        return config.name();
    }

    public double latitude() {
        return config.latitude();
    }

    public double longitude() {
        return config.longitude();
    }

    public double radiusMeters() {
        return config.radiusMeters();
    }

    public static boolean isValidCourt(int court) {
        return court >= 1 && court <= COURT_COUNT;
    }

    /** A session must start on the hour and end no later than closing time. */
    public static boolean isValidSession(LocalTime start, int durationHours) {
        return start.getMinute() == 0 && start.getSecond() == 0 && start.getNano() == 0
                && !start.isBefore(OPENS)
                && !start.plusHours(durationHours).isAfter(CLOSES)
                && start.plusHours(durationHours).isAfter(start);
    }

    public double distanceMeters(double latitude, double longitude) {
        double lat1 = Math.toRadians(config.latitude());
        double lat2 = Math.toRadians(latitude);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(longitude - config.longitude());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    public boolean isInside(double latitude, double longitude) {
        return distanceMeters(latitude, longitude) <= config.radiusMeters();
    }
}
