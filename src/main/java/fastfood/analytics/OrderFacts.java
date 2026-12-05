package fastfood.analytics;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderFacts {
    public record Fact(long orderId, long issuedEpochMs, BigDecimal total) {}

    private final JdbcClient jdbc;

    public OrderFacts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Fact> pendingBatch() {
        return jdbc.sql("""
                SELECT order_id, issued_at, total FROM order_facts
                WHERE exported_at IS NULL ORDER BY order_id LIMIT 200
                """).query((row, number) -> new Fact(row.getLong("order_id"),
                row.getObject("issued_at", OffsetDateTime.class).toInstant().toEpochMilli(),
                row.getBigDecimal("total"))).list();
    }

    void markExported(List<Fact> facts) {
        jdbc.sql("UPDATE order_facts SET exported_at = CURRENT_TIMESTAMP WHERE order_id IN (:ids)")
                .param("ids", facts.stream().map(Fact::orderId).toList()).update();
    }

    int requeue() {
        return jdbc.sql("UPDATE order_facts SET exported_at = NULL WHERE exported_at IS NOT NULL").update();
    }

    long pendingCount(OffsetDateTime from, OffsetDateTime until) {
        return jdbc.sql("""
                SELECT count(*) FROM order_facts
                WHERE exported_at IS NULL AND issued_at >= :from AND issued_at < :until
                """).param("from", from).param("until", until).query(Long.class).single();
    }
}
