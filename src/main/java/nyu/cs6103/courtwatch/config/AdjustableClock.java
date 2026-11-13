package nyu.cs6103.courtwatch.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A clock that follows real time but can be shifted. Used only by the demo profile and tests,
 * because the classroom demo happens outside real session hours.
 */
public final class AdjustableClock extends Clock {

    private final ZoneId zone;
    private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);
    /** When set, time stands still; tests use this to hit exact boundaries. */
    private final AtomicReference<Instant> frozen = new AtomicReference<>();

    public AdjustableClock(ZoneId zone) {
        this.zone = zone;
    }

    /** Jumps to the target and keeps running from there. */
    public void setNow(ZonedDateTime target) {
        frozen.set(null);
        offset.set(Duration.between(Instant.now(), target.toInstant()));
    }

    public void freezeAt(ZonedDateTime target) {
        frozen.set(target.toInstant());
    }

    public void reset() {
        frozen.set(null);
        offset.set(Duration.ZERO);
    }

    public boolean isShifted() {
        return frozen.get() != null || !offset.get().isZero();
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        AdjustableClock copy = new AdjustableClock(newZone);
        copy.offset.set(offset.get());
        copy.frozen.set(frozen.get());
        return copy;
    }

    @Override
    public Instant instant() {
        Instant fixed = frozen.get();
        return fixed != null ? fixed : Instant.now().plus(offset.get());
    }
}
