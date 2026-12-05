package fastfood;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FastFoodApplication {
    public static void main(String[] args) {
        SpringApplication.run(FastFoodApplication.class, args);
    }

    @Bean
    Clock restaurantClock(@Value("${ff.restaurant-zone}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
