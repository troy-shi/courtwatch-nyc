package nyu.cs6103.courtwatch.report;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record Report(
        long id,
        long scheduleId,
        long reporterId,
        int court,
        LocalTime startTime,
        int durationHours,
        PlayType playType,
        boolean locationValid,
        BigDecimal distanceMeters,
        Status status,
        String rejectionReason,
        Source source,
        OffsetDateTime receivedAt) {

    public enum Status { PENDING_PROCESSING, PENDING_REVIEW, CONFIRMED, CONFLICT, REJECTED, CANCELLED, REVOKED, RESOLVED }

    /**
     * A booking (by a player or from an administrator's transcription), or a sheet check: a player says the app and
     * the paper sheet disagree about a court hour, and an administrator decides what to fix.
     */
    public enum Source {
        PLAYER, ADMIN_TRANSCRIPTION, SHEET_CHECK
    }

    /**
     * Singles: two players for one hour. Doubles (or a group taking turns): four to eight players
     * for one hour or two consecutive hours.
     */
    public enum PlayType {
        SINGLES(2, 2, 1), DOUBLES(4, 8, 2);

        private final int minPlayers;
        private final int maxPlayers;
        private final int maxHours;

        PlayType(int minPlayers, int maxPlayers, int maxHours) {
            this.minPlayers = minPlayers;
            this.maxPlayers = maxPlayers;
            this.maxHours = maxHours;
        }

        public int minPlayers() {
            return minPlayers;
        }

        public int maxPlayers() {
            return maxPlayers;
        }

        public int maxHours() {
            return maxHours;
        }

        public boolean allowsHours(int hours) {
            return hours >= 1 && hours <= maxHours;
        }
    }

    /** Not confirmed and not finished: the player may still withdraw it or change the players. */
    public boolean isOpen() {
        return isUndecided() || status == Status.CONFLICT;
    }

    public boolean isUndecided() {
        return status == Status.PENDING_PROCESSING || status == Status.PENDING_REVIEW;
    }

    public record Participant(int position, String fullName, String permitNumber) {
    }
}
