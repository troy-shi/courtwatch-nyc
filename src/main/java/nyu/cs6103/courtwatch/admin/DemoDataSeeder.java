package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.time.Clock;
import java.util.List;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.RegistrationService;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.VenueRepository;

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

    /** test1 … test50: name testN, permit TESTN, email testN@gmail.com. */
    private static final List<DemoPlayer> PLAYERS = IntStream.rangeClosed(1, 50)
            .mapToObj(n -> new DemoPlayer("test" + n, "TEST" + n, "test" + n + "@gmail.com"))
            .toList();

    private final AccountRepository accounts;
    private final RegistrationService registration;
    private final ScheduleRepository schedules;
    private final ScheduleService scheduleService;
    private final VenueRepository venues;
    private final Clock clock;

    public DemoDataSeeder(AccountRepository accounts, RegistrationService registration, ScheduleRepository schedules,
            ScheduleService scheduleService, VenueRepository venues, Clock clock) {
        this.accounts = accounts;
        this.registration = registration;
        this.schedules = schedules;
        this.scheduleService = scheduleService;
        this.venues = venues;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accounts.findByEmail(ADMIN_EMAIL).isEmpty()) {
            registration.createAdministrator("Demo Administrator", "ADMIN-DEMO-001", ADMIN_EMAIL, ADMIN_PASSWORD);
        }
        for (DemoPlayer player : PLAYERS) {
            long id = accounts.findByEmail(player.email()).map(Account::id).orElseGet(
                    () -> registration.register(player.name(), player.permit(), player.email(), PLAYER_PASSWORD));
            accounts.setDisplayNameIfMissing(id, player.name());
        }
        // Today's sheet is published for every venue so the demo can start right away.
        LocalDate today = LocalDate.now(clock);
        long adminId = accounts.findByEmail(ADMIN_EMAIL).orElseThrow().id();
        venues.findAll().stream()
                .filter(venue -> schedules.findByDate(venue.id(), today).isEmpty())
                .forEach(venue -> scheduleService.publish(venue.id(), today, adminId));
        log.info("Demo data ready: administrator {} and {} synthetic players", ADMIN_EMAIL, PLAYERS.size());
    }
}
