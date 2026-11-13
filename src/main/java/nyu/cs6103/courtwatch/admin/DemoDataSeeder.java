package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.RegistrationService;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.Venue;

/**
 * Synthetic demo accounts and today's published sheet. All names, permits, emails, and
 * passwords here are invented test values.
 */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    public static final String ADMIN_EMAIL = "admin@courtwatch.test";
    public static final String ADMIN_PASSWORD = "demo-admin-2026";
    public static final String PLAYER_PASSWORD = "demo-player-2026";

    private record DemoPlayer(String name, String permit, String email) {
    }

    private static final List<DemoPlayer> PLAYERS = List.of(
            new DemoPlayer("Avery Test", "TEST-1001", "avery@courtwatch.test"),
            new DemoPlayer("Blair Sample", "TEST-1002", "blair@courtwatch.test"),
            new DemoPlayer("Casey Demo", "TEST-1003", "casey@courtwatch.test"),
            new DemoPlayer("Devon Mock", "TEST-1004", "devon@courtwatch.test"));

    private final AccountRepository accounts;
    private final RegistrationService registration;
    private final ScheduleRepository schedules;
    private final ScheduleService scheduleService;
    private final Venue venue;
    private final Clock clock;

    public DemoDataSeeder(AccountRepository accounts, RegistrationService registration, ScheduleRepository schedules,
            ScheduleService scheduleService, Venue venue, Clock clock) {
        this.accounts = accounts;
        this.registration = registration;
        this.schedules = schedules;
        this.scheduleService = scheduleService;
        this.venue = venue;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accounts.findByEmail(ADMIN_EMAIL).isEmpty()) {
            registration.createAdministrator("Demo Administrator", "ADMIN-DEMO-001", ADMIN_EMAIL, ADMIN_PASSWORD);
        }
        for (DemoPlayer player : PLAYERS) {
            if (accounts.findByEmail(player.email()).isEmpty()) {
                registration.register(player.name(), player.permit(), player.email(), PLAYER_PASSWORD);
            }
        }
        LocalDate today = LocalDate.now(clock);
        if (schedules.findByDate(venue.name(), today).isEmpty()) {
            long adminId = accounts.findByEmail(ADMIN_EMAIL).orElseThrow().id();
            scheduleService.publish(today, adminId);
        }
        log.info("Demo data ready: administrator {} and {} synthetic players", ADMIN_EMAIL, PLAYERS.size());
    }
}
