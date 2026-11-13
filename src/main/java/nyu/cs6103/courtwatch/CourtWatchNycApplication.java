package nyu.cs6103.courtwatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;

@SpringBootApplication
@EnableConfigurationProperties(CourtWatchProperties.class)
public class CourtWatchNycApplication {

	public static void main(String[] args) {
		SpringApplication.run(CourtWatchNycApplication.class, args);
	}

}
