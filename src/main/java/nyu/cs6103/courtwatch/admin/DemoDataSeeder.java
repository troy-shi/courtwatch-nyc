package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.RegistrationService;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.VenueRepository;

/**
 * Synthetic demo accounts (one administrator and 50 players) and today's published sheet: no bookings, reports, or
 * warnings. All names, permits, emails, and passwords here are invented test values.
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

    public DemoDataSeeder(AccountRepository accounts, RegistrationService registration, ScheduleRepository schedules,
            ScheduleService scheduleService, VenueRepository venues) {
        this.accounts = accounts;
        this.registration = registration;
        this.schedules = schedules;
        this.scheduleService = scheduleService;
        this.venues = venues;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Found by role: the demo administrator's email and permit may be changed by hand on a running site.
        if (accounts.findFirstAdminId().isEmpty()) {
            registration.createAdministrator("Demo Administrator", "ADMIN-DEMO-001", ADMIN_EMAIL, ADMIN_PASSWORD);
        }
        for (DemoPlayer player : PLAYERS) {
            // Found by permit, the account's lasting identity: a test account's email may be changed by hand.
            long id = accounts.findByLogin(player.permit()).map(Account::id).orElseGet(
                    () -> registration.register(player.name(), player.permit(), player.email(), PLAYER_PASSWORD));
            accounts.setDisplayNameIfMissing(id, player.name());
        }
        publishToday();
        log.info("Demo data ready: an administrator and {} synthetic players", PLAYERS.size());
    }

    /**
     * Today's sheet is published for every venue so the demo can start right away, and again each minute so a
     * demo left running past midnight (or a test clock moved to another day) still has a sheet for today.
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    void publishToday() {
        LocalDate today = scheduleService.today();
        long adminId = adminId();
        venues.findVisible().stream()
                .filter(venue -> schedules.findByDate(venue.id(), today).isEmpty())
                .forEach(venue -> scheduleService.publish(venue.id(), today, adminId));
    }

    private long adminId() {
        return accounts.findFirstAdminId().orElseThrow();
    }
}
