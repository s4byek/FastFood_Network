package fastfood.purchasing.adapter;

import fastfood.purchasing.domain.Delivery;
import fastfood.purchasing.domain.SupplyOrder;
import fastfood.purchasing.port.PurchaseStore;
import fastfood.purchasing.port.Purchasing;
import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPurchaseStore implements PurchaseStore {
    private static final String SELECT = """
            SELECT o.id, o.supplier_id, o.created_at, o.status AS order_status,
                   s.title AS supplier, d.status AS delivery_status, d.rejection_reason
            FROM supply_orders o JOIN suppliers s ON s.id = o.supplier_id
            LEFT JOIN deliveries d ON d.order_id = o.id
            """;

    private final JdbcClient jdbc;

    public JdbcPurchaseStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long create(long supplierId) {
        return jdbc.sql("INSERT INTO supply_orders (supplier_id, status) VALUES (:id, 'DRAFT') RETURNING id")
                .param("id", supplierId).query(Long.class).single();
    }

    @Override
    public Purchase load(long id, boolean forUpdate) {
        if (forUpdate) {
            jdbc.sql("SELECT id FROM supply_orders WHERE id = :id FOR UPDATE")
                    .param("id", id).query(Long.class).optional()
                    .orElseThrow(() -> Problem.missing("Закупка №" + id + " не найдена."));
        }
        return jdbc.sql(SELECT + " WHERE o.id = :id").param("id", id).query(this::purchase).optional()
                .orElseThrow(() -> Problem.missing("Закупка №" + id + " не найдена."));
    }

    @Override
    public List<Purchasing.Summary> list() {
        return jdbc.sql(SELECT + " ORDER BY o.id DESC").query(this::purchase).list().stream()
                .map(Purchase::summary).toList();
    }

    @Override
    public List<Purchasing.Line> lines(long id) {
        return jdbc.sql("""
                SELECT l.id, l.product_id, p.title, p.unit, l.quantity, l.expires_on
                FROM supply_lines l JOIN products p ON p.id = l.product_id
                WHERE l.order_id = :id ORDER BY l.id
                """).param("id", id).query((row, number) -> new Purchasing.Line(row.getLong("id"),
                row.getLong("product_id"), row.getString("title"), row.getString("unit"),
                row.getBigDecimal("quantity"), row.getObject("expires_on", LocalDate.class))).list();
    }

    @Override
    public String productUnit(long productId) {
        return jdbc.sql("SELECT unit FROM products WHERE id = :id").param("id", productId)
                .query(String.class).optional().orElseThrow(() -> Problem.missing("Продукт не найден."));
    }

    @Override
    public void putLine(long id, long productId, BigDecimal quantity) {
        int changes = jdbc.sql("""
                INSERT INTO supply_lines (order_id, product_id, quantity)
                SELECT :order, id, :qty FROM products WHERE id = :product
                ON CONFLICT (order_id, product_id) DO UPDATE SET quantity = excluded.quantity
                """).param("order", id).param("product", productId).param("qty", quantity).update();
        if (changes == 0) {
            throw Problem.missing("Продукт не найден.");
        }
    }

    @Override
    public void removeLine(long id, long productId) {
        jdbc.sql("DELETE FROM supply_lines WHERE order_id = :id AND product_id = :product")
                .param("id", id).param("product", productId).update();
    }

    @Override
    public void setExpiration(long lineId, LocalDate expiresOn) {
        jdbc.sql("UPDATE supply_lines SET expires_on = :expires WHERE id = :id")
                .param("id", lineId).param("expires", expiresOn).update();
    }

    @Override
    public void save(SupplyOrder order, Delivery delivery) {
        jdbc.sql("UPDATE supply_orders SET status = :status WHERE id = :id")
                .param("id", order.id()).param("status", order.status().name()).update();
        if (delivery != null) {
            jdbc.sql("""
                    INSERT INTO deliveries (order_id, status, rejection_reason) VALUES (:id, :status, :reason)
                    ON CONFLICT (order_id) DO UPDATE SET status = excluded.status,
                        rejection_reason = excluded.rejection_reason
                    """).param("id", order.id()).param("status", delivery.status().name())
                    .param("reason", delivery.rejectionReason()).update();
        }
    }

    private Purchase purchase(ResultSet row, int number) throws SQLException {
        SupplyOrder order = new SupplyOrder(row.getLong("id"), row.getLong("supplier_id"),
                SupplyOrder.Status.valueOf(row.getString("order_status")));
        String deliveryStatus = row.getString("delivery_status");
        Delivery delivery = deliveryStatus == null ? null : new Delivery(
                Delivery.Status.valueOf(deliveryStatus), row.getString("rejection_reason"));
        return new Purchase(order, delivery, row.getString("supplier"),
                row.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
