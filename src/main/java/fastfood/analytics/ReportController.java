package fastfood.analytics;

import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController {
    public record Report(long orders, BigDecimal total, long pending, List<ClickHouseReport.IssuedOrder> recent) {}

    private final ClickHouseReport clickHouse;
    private final OrderFacts facts;
    private final ProjectionWorker projection;
    private final Clock clock;

    public ReportController(ClickHouseReport clickHouse, OrderFacts facts, ProjectionWorker projection, Clock clock) {
        this.clickHouse = clickHouse;
        this.facts = facts;
        this.projection = projection;
        this.clock = clock;
    }

    @GetMapping("/api/report")
    public Report report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (to.isBefore(from)) {
            throw Problem.invalid("Дата окончания должна быть не раньше начала периода.");
        }
        ZoneId zone = clock.getZone();
        OffsetDateTime start;
        OffsetDateTime end;
        long fromMillis;
        long untilMillis;
        try {
            start = from.atStartOfDay(zone).toOffsetDateTime();
            end = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
            fromMillis = start.toInstant().toEpochMilli();
            untilMillis = end.toInstant().toEpochMilli();
        } catch (ArithmeticException | DateTimeException error) {
            throw Problem.invalid("Период выходит за диапазон дат отчёта.");
        }
        long pending = facts.pendingCount(start, end);
        ClickHouseReport.Totals totals = clickHouse.read(fromMillis, untilMillis);
        return new Report(totals.orders(), totals.total(), pending, totals.recent());
    }

    @PostMapping("/api/report/replay")
    public Map<String, Integer> replay() {
        return Map.of("requeued", projection.replay());
    }
}
