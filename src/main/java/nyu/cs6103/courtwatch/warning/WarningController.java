package nyu.cs6103.courtwatch.warning;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.CurrentAccounts;

@RestController
public class WarningController {

    private final WarningService warningService;
    private final WarningRepository warnings;
    private final CurrentAccounts currentAccounts;

    public WarningController(WarningService warningService, WarningRepository warnings,
            CurrentAccounts currentAccounts) {
        this.warningService = warningService;
        this.warnings = warnings;
        this.currentAccounts = currentAccounts;
    }

    public record ExplanationRequest(@NotBlank @Size(max = 2000) String explanation) {
    }

    /** accountId: the player the administrator chose by hand; another player than the warning's moves the warning. */
    public record DecisionRequest(@NotNull WarningService.Decision decision, Long accountId) {
    }

    /** reportingPausedUntil is null unless three confirmed warnings pause the player's reporting right now. */
    public record MyWarnings(List<WarningRepository.WarningView> warnings, int confirmedCount,
            OffsetDateTime reportingPausedUntil) {
    }

    @GetMapping("/api/warnings/mine")
    public MyWarnings mine(Authentication authentication) {
        long accountId = currentAccounts.require(authentication).id();
        return new MyWarnings(warnings.listForAccount(accountId), warnings.countConfirmed(accountId),
                warningService.reportingPausedUntil(accountId).orElse(null));
    }

    @PostMapping("/api/warnings/{id}/explanations")
    public Map<String, String> explain(@PathVariable long id, @Valid @RequestBody ExplanationRequest request,
            Authentication authentication) {
        warningService.explain(id, currentAccounts.require(authentication).id(), request.explanation());
        return Map.of("status", "EXPLAINED");
    }

    @PostMapping("/api/warnings/{id}/appeal")
    public Map<String, String> appeal(@PathVariable long id, @Valid @RequestBody ExplanationRequest request,
            Authentication authentication) {
        warningService.appeal(id, currentAccounts.require(authentication).id(), request.explanation());
        return Map.of("status", "APPEALED");
    }

    /** Open warnings and open appeals, oldest first. */
    @GetMapping("/api/admin/warnings")
    public List<WarningRepository.WarningView> open(
            @RequestParam(defaultValue = "PENDING,EXPLAINED,APPEALED") List<String> status) {
        return warnings.listByStatuses(status);
    }

    @GetMapping("/api/admin/warnings/recent-decisions")
    public List<WarningRepository.WarningView> recentDecisions() {
        return warnings.recentDecisions();
    }

    /** A warning on its own; one that comes with a report's decision is sent with that decision. */
    @PostMapping("/api/admin/warnings")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> warn(@Valid @RequestBody WarningService.NewWarning request, Authentication authentication) {
        return Map.of("id", warningService.warn(request, null, null, currentAccounts.require(authentication).id()));
    }

    @PostMapping("/api/admin/warnings/{id}/decision")
    public Map<String, String> decide(@PathVariable long id, @Valid @RequestBody DecisionRequest request,
            Authentication authentication) {
        WarningService.Decided decided = warningService.decide(id, currentAccounts.require(authentication).id(),
                request.decision(), request.accountId());
        return decided.movedToWarningId() == null ? Map.of("status", decided.status())
                : Map.of("status", "MOVED", "movedToWarningId", String.valueOf(decided.movedToWarningId()));
    }
}
