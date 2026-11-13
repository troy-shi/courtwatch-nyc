package nyu.cs6103.courtwatch.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    @Bean
    ZoneId venueZone(CourtWatchProperties properties) {
        return ZoneId.of(properties.timeZone());
    }

    @Bean
    Clock clock(CourtWatchProperties properties, ZoneId venueZone) {
        if (properties.adjustableClock()) {
            return new AdjustableClock(venueZone);
        }
        return Clock.system(venueZone);
    }
}
