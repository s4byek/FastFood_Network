package fastfood.orders;

import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderStore {
    public record OrderSummary(long id, CustomerOrder.Status status, Instant createdAt,
                               int positions, int preparedPositions, BigDecimal total) {}
    public record HistoryEntry(Instant happenedAt, String description) {}

    private record Header(long id, CustomerOrder.Status status, Instant createdAt, Instant issuedAt) {}

    private final JdbcClient jdbc;

    public OrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    long create() {
        return jdbc.sql("INSERT INTO customer_orders (status) VALUES ('DRAFT') RETURNING id")
                .query(Long.class).single();
    }

    CustomerOrder load(long id, boolean forUpdate) {
        String sql = "SELECT id, status, created_at, issued_at FROM customer_orders WHERE id = :id";
        if (forUpdate) {
            sql += " FOR UPDATE";
        }
        Header header = jdbc.sql(sql).param("id", id).query((row, number) ->
                new Header(row.getLong("id"), status(row), instant(row, "created_at"), instant(row, "issued_at")))
                .optional().orElseThrow(() -> Problem.missing("Заказ №" + id + " не найден."));
        List<CustomerOrder.Line> lines = jdbc.sql("""
                SELECT menu_item_id, title, price, quantity, prepared FROM order_lines
                WHERE order_id = :id ORDER BY menu_item_id
                """).param("id", id).query((row, number) ->
                new CustomerOrder.Line(row.getLong("menu_item_id"), row.getString("title"),
                        row.getBigDecimal("price"), row.getInt("quantity"), row.getBoolean("prepared"))).list();
        return new CustomerOrder(id, header.status(), header.createdAt(), header.issuedAt(), lines);
    }

    void save(CustomerOrder order) {
        OffsetDateTime issuedAt = order.issuedAt() == null ? null : order.issuedAt().atOffset(ZoneOffset.UTC);
        jdbc.sql("UPDATE customer_orders SET status = :status, issued_at = :issued WHERE id = :id")
                .param("status", order.status().name()).param("issued", issuedAt).param("id", order.id()).update();
        jdbc.sql("DELETE FROM order_lines WHERE order_id = :id").param("id", order.id()).update();
        for (CustomerOrder.Line line : order.lines()) {
            jdbc.sql("""
                    INSERT INTO order_lines (order_id, menu_item_id, title, price, quantity, prepared)
                    VALUES (:order, :item, :title, :price, :qty, :prepared)
                    """).param("order", order.id()).param("item", line.menuItemId()).param("title", line.title())
                    .param("price", line.price()).param("qty", line.quantity()).param("prepared", line.prepared()).update();
        }
    }

    void log(long id, String description) {
        jdbc.sql("INSERT INTO order_events (order_id, description) VALUES (:id, :description)")
                .param("id", id).param("description", description).update();
    }

    void addIssuedFact(CustomerOrder order) {
        jdbc.sql("""
                INSERT INTO order_facts (order_id, issued_at, total) VALUES (:id, :issued, :total)
                """).param("id", order.id()).param("issued", order.issuedAt().atOffset(ZoneOffset.UTC))
                .param("total", order.total()).update();
    }

    List<CustomerOrder.MenuItem> menu() {
        return jdbc.sql("SELECT id, title, price FROM menu_items ORDER BY id")
                .query((row, number) -> new CustomerOrder.MenuItem(row.getLong("id"), row.getString("title"),
                        row.getBigDecimal("price"))).list();
    }

    List<OrderSummary> list() {
        return jdbc.sql("""
                SELECT o.id, o.status, o.created_at, count(l.menu_item_id) AS positions,
                       count(l.menu_item_id) FILTER (WHERE l.prepared) AS prepared,
                       coalesce(sum(l.price * l.quantity), 0) AS total
                FROM customer_orders o LEFT JOIN order_lines l ON o.id = l.order_id
                GROUP BY o.id ORDER BY o.id DESC
                """).query((row, number) -> new OrderSummary(row.getLong("id"), status(row), instant(row, "created_at"),
                row.getInt("positions"), row.getInt("prepared"), row.getBigDecimal("total"))).list();
    }

    List<HistoryEntry> history(long id) {
        return jdbc.sql("SELECT happened_at, description FROM order_events WHERE order_id = :id ORDER BY id")
                .param("id", id).query((row, number) ->
                        new HistoryEntry(instant(row, "happened_at"), row.getString("description"))).list();
    }

    private static CustomerOrder.Status status(ResultSet row) throws SQLException {
        return CustomerOrder.Status.valueOf(row.getString("status"));
    }

    private static Instant instant(ResultSet row, String name) throws SQLException {
        OffsetDateTime value = row.getObject(name, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
