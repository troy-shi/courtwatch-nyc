package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleService;

@RestController
@RequestMapping("/api/admin/schedules")
public class AdminScheduleController {

    private final ScheduleService schedules;
    private final TranscriptionService transcriptions;
    private final CurrentAccounts currentAccounts;

    public AdminScheduleController(ScheduleService schedules, TranscriptionService transcriptions,
            CurrentAccounts currentAccounts) {
        this.schedules = schedules;
        this.transcriptions = transcriptions;
        this.currentAccounts = currentAccounts;
    }

    public record PublishRequest(@NotNull LocalDate date) {
    }

    public record TranscriptionRequest(@NotEmpty @Valid List<TranscriptionService.Entry> entries) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Schedule publish(@Valid @RequestBody PublishRequest request, Authentication authentication) {
        return schedules.publish(request.date(), currentAccounts.require(authentication).id());
    }

    @PostMapping("/{date}/transcriptions")
    public Map<String, Object> transcribe(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody TranscriptionRequest request,
            Authentication authentication) {
        List<TranscriptionService.EntryResult> results =
                transcriptions.transcribe(date, request.entries(), currentAccounts.require(authentication).id());
        return Map.of("results", results);
    }
}
