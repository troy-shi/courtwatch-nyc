package nyu.cs6103.courtwatch.support;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.config.AdjustableClock;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;

/**
 * Shared setup: real PostgreSQL, Flyway schema, a fixed test clock, and job polling turned off so
 * each test drains background work explicitly.
 */
@SpringBootTest(properties = {
        "courtwatch.jobs.auto-poll=false",
        "courtwatch.adjustable-clock=true",
        "courtwatch.ocr.engine=demo",
        "courtwatch.upload-dir=target/test-uploads",
        "courtwatch.password-pepper=test-only-pepper",
        "spring.datasource.hikari.maximum-pool-size=30",
        "logging.level.io.zonky.test.db.postgres=WARN" })
@Import(RecordingMailer.class)
public abstract class PostgresIntegrationTest {

    /** A Monday in the venue's time zone; tests move the clock within this day. */
    protected static final LocalDate DAY = LocalDate.of(2026, 11, 16);
    protected static final double INSIDE_LAT = 40.6916;
    protected static final double INSIDE_LON = -73.9757;
    protected static final double OUTSIDE_LAT = 40.7580;
    protected static final double OUTSIDE_LON = -73.9855;
    /** A precomputed hash keeps bulk test accounts fast; these accounts never log in. */
    private static final String UNUSED_HASH = "$2a$12$abcdefghijklmnopqrstuuJ8m1yYhG5wH2Yd0xS3Qy9p1sV4aB6cO";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", EmbeddedPostgresHolder::jdbcUrl);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @Autowired
    protected JdbcClient jdbc;
    @Autowired
    protected Clock clock;
    @Autowired
    protected ZoneId venueZone;
    @Autowired
    protected AccountRepository accounts;
    @Autowired
    protected ScheduleService schedules;
    @Autowired
    protected ReportService reportService;
    @Autowired
    protected JobDispatcher dispatcher;
    @Autowired
    protected RecordingMailer mailer;
    @Autowired
    protected VenueRepository venues;

    /** The venue every test uses, created by migration V7. */
    protected Venue venue() {
        return venues.requireSlug("fort-greene-park");
    }

    @BeforeEach
    void resetDatabaseAndClock() {
        jdbc.sql("""
                TRUNCATE audit_events, background_jobs, warning_explanations, warnings, check_ins,
                         session_participants, confirmed_slots, confirmed_sessions, ocr_results, evidence_files,
                         report_participants, sheet_observations, reports, published_schedules, accounts,
                         email_verifications
                RESTART IDENTITY CASCADE
                """).update();
        // Venues added by a test go away; the seeded Fort Greene Park stays.
        jdbc.sql("DELETE FROM venues WHERE slug <> 'fort-greene-park'").update();
        mailer.reset();
        setTime(LocalTime.of(8, 0));
    }

    protected AdjustableClock adjustableClock() {
        return (AdjustableClock) clock;
    }

    /** Freezes the clock so boundary tests are exact. */
    protected void setTime(LocalTime time) {
        adjustableClock().freezeAt(LocalDateTime.of(DAY, time).atZone(venueZone));
    }

    protected Account player(String name, String permit) {
        long id = accounts.insert(name, permit, permit.toLowerCase() + "@courtwatch.test", UNUSED_HASH,
                Account.Role.PLAYER);
        return accounts.findById(id).orElseThrow();
    }

    protected Account admin() {
        long id = accounts.insert("Test Admin", "ADMIN-TEST-1", "admin@courtwatch.test", UNUSED_HASH,
                Account.Role.ADMIN);
        return accounts.findById(id).orElseThrow();
    }

    protected Schedule publishDay(Account admin) {
        return schedules.publish(venue().id(), DAY, admin.id());
    }

    protected static MockMultipartFile photo(byte[] bytes) {
        return new MockMultipartFile("photo", "entry.png", "image/png", bytes);
    }

    protected static Report.Participant participant(Account account) {
        return new Report.Participant(0, account.fullName(), account.permitNumber());
    }

    protected static Report.Participant guest(String name, String permit) {
        return new Report.Participant(0, name, permit);
    }

    /** An on-site code issued to a player standing at Fort Greene. */
    protected ReportService.SiteCode siteCode(Account reporter, int court, String time) {
        return reportService.issueSiteCode(reporter, venue().id(), court, LocalTime.parse(time), INSIDE_LAT, INSIDE_LON);
    }

    protected ReportService.SubmitResult submitSingles(Account reporter, Report.Participant partner, int court,
            String time, byte[] photo) {
        return submitSingles(reporter, partner, court, time, photo, siteCode(reporter, court, time));
    }

    private ReportService.SubmitResult submitSingles(Account reporter, Report.Participant partner, int court,
            String time, byte[] photo, ReportService.SiteCode code) {
        return reportService.submit(reporter, new ReportService.SubmitCommand(venue().id(), court, LocalTime.parse(time),
                Report.PlayType.SINGLES, 1, INSIDE_LAT, INSIDE_LON, List.of(participant(reporter), partner), code.id()),
                photo(photo));
    }

    /** A synthetic photo showing exactly the reporter's entry and the on-site code issued for it. */
    protected ReportService.SubmitResult submitMatchingSingles(Account reporter, Report.Participant partner, int court,
            String time) {
        ReportService.SiteCode code = siteCode(reporter, court, time);
        return submitSingles(reporter, partner, court, time,
                SyntheticPhotos.entry(reporter.fullName(), reporter.permitNumber(), court, time, 0.95, code.code()), code);
    }

    protected void drainJobs() {
        dispatcher.drain(Duration.ofSeconds(60));
    }

    protected String reportStatus(long reportId) {
        return jdbc.sql("SELECT status FROM reports WHERE id = :id").param("id", reportId).query(String.class).single();
    }

    protected int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }
}
