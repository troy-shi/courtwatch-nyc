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

    public enum Status { PENDING_PROCESSING, PENDING_REVIEW, CONFIRMED, CONFLICT, REJECTED, CANCELLED, REVOKED }

    public enum Source { PLAYER, ADMIN_TRANSCRIPTION }

    /** Fort Greene rules: singles book one hour for two players, doubles two hours for four. */
    public enum PlayType {
        SINGLES(1, 2), DOUBLES(2, 4);

        private final int durationHours;
        private final int players;

        PlayType(int durationHours, int players) {
            this.durationHours = durationHours;
            this.players = players;
        }

        public int durationHours() {
            return durationHours;
        }

        public int players() {
            return players;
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
