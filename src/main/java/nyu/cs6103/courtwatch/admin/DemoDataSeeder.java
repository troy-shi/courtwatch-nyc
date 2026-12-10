package nyu.cs6103.courtwatch.admin;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.RegistrationService;
import nyu.cs6103.courtwatch.confirmation.ConfirmationRepository;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;

/**
 * Synthetic demo accounts, today's published sheet, and a few weeks of past sheets. All names, permits, emails,
 * passwords, and past bookings here are invented test values.
 */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    public static final String ADMIN_EMAIL = "admin@courtwatch.test";
    public static final String ADMIN_PASSWORD = "demo-admin-2026";
    public static final String PLAYER_PASSWORD = "demo-player-2026";
    /** Six weeks of past sheets give every weekday enough history for the "usually busy" chart. */
    private static final int HISTORY_DAYS = 42;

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
    private final ReportRepository reports;
    private final ConfirmationRepository confirmations;
    private final TransactionTemplate transactions;
    private final ZoneId venueZone;

    public DemoDataSeeder(AccountRepository accounts, RegistrationService registration, ScheduleRepository schedules,
            ScheduleService scheduleService, VenueRepository venues, ReportRepository reports,
            ConfirmationRepository confirmations, PlatformTransactionManager transactionManager, ZoneId venueZone) {
        this.accounts = accounts;
        this.registration = registration;
        this.schedules = schedules;
        this.scheduleService = scheduleService;
        this.venues = venues;
        this.reports = reports;
        this.confirmations = confirmations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.venueZone = venueZone;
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
        seedPastSheets();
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
        venues.findAll().stream()
                .filter(venue -> schedules.findByDate(venue.id(), today).isEmpty())
                .forEach(venue -> scheduleService.publish(venue.id(), today, adminId));
    }

    /**
     * Past days without a sheet get one with invented bookings, recorded as if an administrator had transcribed
     * the paper sheet. Days that already have a sheet are never touched, so real demo activity stays as it was.
     */
    private void seedPastSheets() {
        LocalDate today = scheduleService.today();
        long adminId = adminId();
        for (Venue venue : venues.findAll()) {
            for (LocalDate day = today.minusDays(HISTORY_DAYS); day.isBefore(today); day = day.plusDays(1)) {
                LocalDate date = day;
                if (schedules.findByDate(venue.id(), date).isEmpty()) {
                    transactions.executeWithoutResult(status -> seedPastSheet(venue, date, adminId));
                }
            }
        }
    }

    private void seedPastSheet(Venue venue, LocalDate date, long adminId) {
        OffsetDateTime at = date.atTime(venue.opens()).atZone(venueZone).toOffsetDateTime();
        long scheduleId = schedules.insert(venue.id(), date, adminId, at).orElseThrow();
        Random random = new Random(venue.id() * 1_000_000 + date.toEpochDay());
        for (LocalTime hour : venue.hours()) {
            double share = typicalShare(date.getDayOfWeek(), hour.getHour());
            for (int court : venue.courts()) {
                if (random.nextDouble() < share) {
                    long reportId = reports.insert(new ReportRepository.NewReport(scheduleId, adminId, court, hour,
                            Report.PlayType.SINGLES, 1, null, null, false, null, Report.Status.CONFIRMED, null,
                            Report.Source.ADMIN_TRANSCRIPTION, at));
                    long sessionId = confirmations.insertSession(reports.findById(reportId).orElseThrow(), at);
                    confirmations.insertSlot(sessionId, scheduleId, court, hour);
                }
            }
        }
    }

    /** An invented but plausible pattern: weekday evenings and weekend daytime are busy, weekday middays quiet. */
    private static double typicalShare(DayOfWeek day, int hour) {
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return hour >= 9 && hour < 18 ? 0.8 : 0.3;
        }
        if (hour >= 17 && hour < 21) {
            return 0.85;
        }
        return hour < 9 ? 0.5 : 0.2;
    }

    private long adminId() {
        return accounts.findFirstAdminId().orElseThrow();
    }
}
