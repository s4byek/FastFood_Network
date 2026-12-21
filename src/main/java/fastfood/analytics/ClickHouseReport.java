package fastfood.analytics;

import fastfood.shared.Problem;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ClickHouseReport {
    public record IssuedOrder(long id, Instant issuedAt, BigDecimal total) {}
    public record Totals(long orders, BigDecimal total, List<IssuedOrder> recent) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1200)).build();
    private final URI endpoint;
    private final String user;
    private final String password;

    public ClickHouseReport(@Value("${ff.clickhouse-url}") String url,
                            @Value("${ff.clickhouse-user}") String user,
                            @Value("${ff.clickhouse-password}") String password) {
        this.endpoint = URI.create(url.replaceAll("/+$", "") + "/?wait_end_of_query=1");
        this.user = user;
        this.password = password;
    }

    void insert(List<OrderFacts.Fact> batch) {
        StringBuilder sql = new StringBuilder("""
                INSERT INTO fastfood.completed_order_facts (order_id, issued_epoch_ms, total) FORMAT TabSeparated
                """);
        for (OrderFacts.Fact fact : batch) {
            sql.append(fact.orderId()).append('\t').append(fact.issuedEpochMs()).append('\t')
                    .append(fact.total().toPlainString()).append('\n');
        }
        execute(sql.toString());
    }

    Totals read(long from, long until) {
        String result = execute("""
                SELECT order_id, issued_ms, order_total,
                       count() OVER (), sum(order_total) OVER ()
                FROM (
                    SELECT order_id, any(issued_epoch_ms) AS issued_ms, any(total) AS order_total
                    FROM fastfood.completed_order_facts
                    WHERE issued_epoch_ms >= %d AND issued_epoch_ms < %d
                    GROUP BY order_id
                )
                ORDER BY issued_ms DESC, order_id DESC
                LIMIT 20
                FORMAT TabSeparated
                """.formatted(from, until)).strip();
        if (result.isEmpty()) {
            return new Totals(0, BigDecimal.ZERO, List.of());
        }
        List<IssuedOrder> recent = new ArrayList<>();
        long count = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (String line : result.split("\\R")) {
            String[] fields = line.split("\t");
            recent.add(new IssuedOrder(Long.parseLong(fields[0]), Instant.ofEpochMilli(Long.parseLong(fields[1])),
                    new BigDecimal(fields[2])));
            count = Long.parseLong(fields[3]);
            total = new BigDecimal(fields[4]);
        }
        return new Totals(count, total, recent);
    }

    private String execute(String sql) {
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(4))
                .header("X-ClickHouse-User", user).header("X-ClickHouse-Key", password)
                .header("Content-Type", "text/plain; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(sql)).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body().startsWith("Code:")) {
                throw new Problem(503, "ClickHouse не выполнил запрос. Проверьте подключение и схему отчёта.");
            }
            return response.body();
        } catch (IOException error) {
            throw new Problem(503, "ClickHouse временно недоступен. Выданные заказы сохранены.");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new Problem(503, "Операция с отчётом прервана.");
        }
    }
}
