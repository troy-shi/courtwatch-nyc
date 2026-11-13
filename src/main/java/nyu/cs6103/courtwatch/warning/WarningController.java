package nyu.cs6103.courtwatch.warning;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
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

    public record DecisionRequest(@NotNull WarningService.Decision decision) {
    }

    @GetMapping("/api/warnings/mine")
    public Map<String, Object> mine(Authentication authentication) {
        long accountId = currentAccounts.require(authentication).id();
        return Map.of(
                "warnings", warnings.listForAccount(accountId),
                "confirmedCount", warnings.countConfirmed(accountId));
    }

    @PostMapping("/api/warnings/{id}/explanations")
    public Map<String, String> explain(@PathVariable long id, @Valid @RequestBody ExplanationRequest request,
            Authentication authentication) {
        warningService.explain(id, currentAccounts.require(authentication).id(), request.explanation());
        return Map.of("status", "EXPLAINED");
    }

    @GetMapping("/api/admin/warnings")
    public List<WarningRepository.WarningView> open(@RequestParam(defaultValue = "PENDING,EXPLAINED") List<String> status) {
        return warnings.listByStatuses(status);
    }

    @PostMapping("/api/admin/warnings/{id}/decision")
    public Map<String, String> decide(@PathVariable long id, @Valid @RequestBody DecisionRequest request,
            Authentication authentication) {
        String status = warningService.decide(id, currentAccounts.require(authentication).id(), request.decision());
        return Map.of("status", status);
    }
}
