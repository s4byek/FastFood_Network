package fastfood.shared;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RestaurantController {
    private final Clock clock;

    public RestaurantController(Clock clock) {
        this.clock = clock;
    }

    @GetMapping("/api/restaurant")
    public Map<String, String> restaurant() {
        return Map.of("date", LocalDate.now(clock).toString(), "zone", clock.getZone().toString());
    }
}
