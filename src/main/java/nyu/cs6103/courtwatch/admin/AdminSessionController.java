package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;

/** Administrator view of confirmed sessions for a day, with revocation. */
@RestController
@RequestMapping("/api/admin/sessions")
public class AdminSessionController {

    private final SessionRepository sessions;
    private final SessionChangeService changes;
    private final CurrentAccounts currentAccounts;

    public AdminSessionController(SessionRepository sessions, SessionChangeService changes,
            CurrentAccounts currentAccounts) {
        this.sessions = sessions;
        this.changes = changes;
        this.currentAccounts = currentAccounts;
    }

    /** warnReporter: also give the player who reported the booking a confirmed warning for a false report. */
    public record RevokeRequest(@Size(max = 300) String reason, boolean warnReporter) {
    }

    @GetMapping
    public List<SessionRepository.AdminView> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return sessions.listForDate(date);
    }

    @PostMapping("/{id}/revoke")
    public SessionChangeService.ChangeResult revoke(@PathVariable long id, @Valid @RequestBody RevokeRequest request,
            Authentication authentication) {
        return changes.revoke(id, currentAccounts.require(authentication).id(), request.reason(), request.warnReporter());
    }
}
