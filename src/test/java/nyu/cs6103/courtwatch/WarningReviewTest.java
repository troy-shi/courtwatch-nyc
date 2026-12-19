package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;
import nyu.cs6103.courtwatch.warning.WarningRepository;
import nyu.cs6103.courtwatch.warning.WarningService;

@AutoConfigureMockMvc
class WarningReviewTest extends PostgresIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired WarningRepository warningRows;
    @Autowired WarningService warningService;

    @Test
    void attendanceWarningIdentifiesThePlayerAndFallsBackToTheBookingPhoto() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long report = submitMatchingSingles(avery, participant(blair), 1, "10:00").reportId();
        drainJobs();
        long session = jdbc.sql("SELECT id FROM confirmed_sessions WHERE source_report_id = :r").param("r", report).query(Long.class).single();
        warningRows.insertSessionWarning(session, blair.id(), "MISSED_CHECK_IN", OffsetDateTime.now(clock));

        mvc.perform(get("/api/admin/warnings").with(user(admin.email()).roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].accountName").value("Blair Sample"))
            .andExpect(jsonPath("$[0].accountPermit").value("TEST-1002"))
            .andExpect(jsonPath("$[0].venueName").value("Fort Greene Park"))
            .andExpect(jsonPath("$[0].evidenceReportId").value(report))
            .andExpect(jsonPath("$[0].evidenceStatus").value("READY"))
            .andExpect(jsonPath("$[0].acceptedCheckIn").value(false));
        mvc.perform(get("/api/admin/reports/" + report + "/evidence").param("thumbnail", "true")
            .with(user(admin.email()).roles("ADMIN"))).andExpect(status().isOk());

        jdbc.sql("INSERT INTO check_ins(session_id,account_id,accepted) VALUES(:s,:a,true)")
            .param("s", session).param("a", blair.id()).update();
        assertThat(warningRows.listByStatuses(WarningRepository.TO_DECIDE).get(0).acceptedCheckIn()).isTrue();
    }

    @Test
    void confirmingForAnotherChosenPlayerMovesTheWarningToThem() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long report = submitMatchingSingles(avery, participant(blair), 1, "10:00").reportId();
        drainJobs();
        long session = jdbc.sql("SELECT id FROM confirmed_sessions WHERE source_report_id = :r").param("r", report).query(Long.class).single();
        warningRows.insertSessionWarning(session, blair.id(), "MISSED_CHECK_IN", OffsetDateTime.now(clock));
        long id = jdbc.sql("SELECT id FROM warnings WHERE account_id = :a").param("a", blair.id()).query(Long.class).single();

        // The administrator chose Avery by hand: Blair's warning is dismissed and Avery gets the same one, confirmed.
        mvc.perform(post("/api/admin/warnings/" + id + "/decision").with(user(admin.email()).roles("ADMIN")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"CONFIRM\",\"accountId\":" + avery.id() + "}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MOVED"));
        assertThat(warningRows.findView(id).orElseThrow().status()).isEqualTo("DISMISSED");
        assertThat(warningRows.countConfirmed(blair.id())).isZero();
        assertThat(warningRows.countConfirmed(avery.id())).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM warnings WHERE account_id = " + avery.id()
            + " AND session_id = " + session + " AND warning_type = 'MISSED_CHECK_IN' AND status = 'CONFIRMED'")).isEqualTo(1);

        // Choosing the player who is already on an appealed warning simply upholds it.
        long moved = warningRows.listForAccount(avery.id()).get(0).id();
        warningService.appeal(moved, avery.id(), "I was there");
        assertThat(warningService.decide(moved, admin.id(), WarningService.Decision.CONFIRM, avery.id()).status())
            .isEqualTo("CONFIRMED");
        assertThat(warningRows.countConfirmed(avery.id())).isEqualTo(1);
    }

    @Test
    void directWarningWithNoReportRemainsReadableAndRecentDecisionsSurviveReload() throws Exception {
        Account admin = admin();
        Account avery = player("Avery Test", "TEST-1001");
        long id = warningService.warn(new WarningService.NewWarning(avery.id(), WarningService.Reason.SHEET_MISMATCH, "Reviewed paper sheet"), null, null, admin.id());
        var view = warningRows.findView(id).orElseThrow();
        assertThat(view.evidenceReportId()).isNull();
        assertThat(view.evidenceStatus()).isNull();
        assertThat(view.accountPermit()).isEqualTo(avery.permitNumber());
        warningService.appeal(id, avery.id(), "Please review again");
        setTime(LocalTime.of(9, 0));
        mvc.perform(post("/api/admin/warnings/" + id + "/decision").with(user(admin.email()).roles("ADMIN")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DISMISS\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISMISSED"));
        mvc.perform(get("/api/admin/warnings/recent-decisions").with(user(admin.email()).roles("ADMIN")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].accountName").value(avery.fullName()))
            .andExpect(jsonPath("$[0].accountPermit").value(avery.permitNumber()))
            .andExpect(jsonPath("$[0].status").value("DISMISSED"))
            .andExpect(jsonPath("$[0].decidedByName").value(admin.fullName()))
            .andExpect(jsonPath("$[0].lastDecisionAt").value("2026-11-16T14:00:00Z"));
        assertThat(warningRows.listByStatuses(WarningRepository.TO_DECIDE)).isEmpty();
    }

    @Test
    void linkedReportAndErasedPhotoAreNotReplacedWithAnUnrelatedImage() throws Exception {
        Account admin = admin();
        publishDay(admin);
        Account avery = player("Avery Test", "TEST-1001");
        Account blair = player("Blair Sample", "TEST-1002");
        long report = submitMatchingSingles(avery, participant(blair), 1, "10:00").reportId();
        drainJobs();
        long id = warningService.warn(new WarningService.NewWarning(avery.id(), WarningService.Reason.SUSPECTED_FALSE_REPORT, "Review photo"), report, null, admin.id());
        warningService.appeal(id, avery.id(), "Please review the photo");
        assertThat(warningRows.findView(id).orElseThrow().evidenceReportId()).isEqualTo(report);
        jdbc.sql("UPDATE evidence_files SET processing_status='ERASED',processed_name=NULL,thumbnail_name=NULL WHERE report_id=:r").param("r", report).update();
        assertThat(warningRows.findView(id).orElseThrow().evidenceStatus()).isEqualTo("ERASED");
        mvc.perform(get("/api/admin/reports/" + report + "/evidence").with(user(admin.email()).roles("ADMIN")))
            .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/warnings/recent-decisions").with(user(avery.email()).roles("PLAYER")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/reports/" + report + "/evidence").with(user(avery.email()).roles("PLAYER")))
            .andExpect(status().isForbidden());
    }

    @Test
    void recentDecisionsAreBoundedAndDoNotIncludeOpenAppeals() {
        Account admin = admin();
        for (int i = 0; i < 7; i++) {
            Account a = player("Player " + i, "LIMIT-" + i);
            long id = warningService.warn(new WarningService.NewWarning(a.id(), WarningService.Reason.SHEET_MISMATCH, null), null, null, admin.id());
            if (i == 6) warningService.appeal(id, a.id(), "Still open");
        }
        assertThat(warningRows.recentDecisions()).hasSize(5)
            .extracting(WarningRepository.WarningView::accountPermit).containsExactly("LIMIT-5", "LIMIT-4", "LIMIT-3", "LIMIT-2", "LIMIT-1");
    }
}
