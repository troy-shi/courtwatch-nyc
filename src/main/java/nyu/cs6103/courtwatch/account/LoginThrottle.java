package nyu.cs6103.courtwatch.account;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Slows down password guessing: after 5 failed sign-ins for the same email from the same address
 * within 15 minutes, that pair is blocked until 15 minutes after the first failure. Kept in memory,
 * which is enough for this single-server prototype; a multi-server setup would store it in the database.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private record Failures(int count, Instant firstAt) {
    }

    private final Map<String, Failures> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Seconds until the next attempt is allowed, or 0 when it is allowed now. */
    public long secondsBlocked(String email, String remoteAddress) {
        Failures current = failures.get(key(email, remoteAddress));
        if (current == null || current.count() < MAX_FAILURES) {
            return 0;
        }
        long left = Duration.between(Instant.now(clock), current.firstAt().plus(WINDOW)).toSeconds();
        return Math.max(left, 0);
    }

    public void recordFailure(String email, String remoteAddress) {
        Instant now = Instant.now(clock);
        failures.compute(key(email, remoteAddress), (key, current) ->
                current == null || expired(current, now) ? new Failures(1, now) : new Failures(current.count() + 1, current.firstAt()));
    }

    public void recordSuccess(String email, String remoteAddress) {
        failures.remove(key(email, remoteAddress));
    }

    @Scheduled(fixedDelay = 600_000)
    void forgetExpired() {
        Instant now = Instant.now(clock);
        failures.values().removeIf(current -> expired(current, now));
    }

    private static boolean expired(Failures current, Instant now) {
        return !now.isBefore(current.firstAt().plus(WINDOW));
    }

    private static String key(String email, String remoteAddress) {
        return (email == null ? "" : email.trim().toLowerCase(Locale.ROOT)) + "|" + remoteAddress;
    }
}
