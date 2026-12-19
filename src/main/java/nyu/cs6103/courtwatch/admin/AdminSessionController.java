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

    /**
     * warnAccountId: also give the player the administrator chose a confirmed warning. warnReporter is the older form
     * (warn whoever reported the booking) and is used only without warnAccountId.
     */
    public record RevokeRequest(@Size(max = 300) String reason, boolean warnReporter, Long warnAccountId) {
    }

    @GetMapping
    public List<SessionRepository.AdminView> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long venueId) {
        return sessions.listForDate(date, venueId);
    }

    @PostMapping("/{id}/revoke")
    public SessionChangeService.ChangeResult revoke(@PathVariable long id, @Valid @RequestBody RevokeRequest request,
            Authentication authentication) {
        long adminId = currentAccounts.require(authentication).id();
        return request.warnAccountId() != null ? changes.revoke(id, adminId, request.reason(), request.warnAccountId())
                : changes.revoke(id, adminId, request.reason(), request.warnReporter());
    }
}
