package nyu.cs6103.courtwatch.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.RegistrationService;

@Component
public class BootstrapAdminConfig implements ApplicationRunner {

    private final CourtWatchProperties properties;
    private final AccountRepository accounts;
    private final RegistrationService registration;

    public BootstrapAdminConfig(
            CourtWatchProperties properties,
            AccountRepository accounts,
            RegistrationService registration) {
        this.properties = properties;
        this.accounts = accounts;
        this.registration = registration;
    }

    @Override
    public void run(ApplicationArguments args) {
        CourtWatchProperties.BootstrapAdmin admin = properties.bootstrapAdmin();
        if (admin == null || admin.email() == null || admin.email().isBlank()
                || admin.password() == null || admin.password().isBlank()) {
            return;
        }
        if (accounts.findByEmail(admin.email()).isEmpty()) {
            registration.createAdministrator(admin.name(), admin.permitNumber(), admin.email(), admin.password());
        }
    }
}
