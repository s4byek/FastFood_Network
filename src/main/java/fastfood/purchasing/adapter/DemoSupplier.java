package fastfood.purchasing.adapter;

import fastfood.purchasing.port.Purchasing;
import fastfood.purchasing.port.SupplierGateway;
import fastfood.shared.Problem;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class DemoSupplier implements SupplierGateway {
    private final JdbcClient jdbc;

    public DemoSupplier(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Purchasing.Supplier> suppliers() {
        return jdbc.sql("SELECT id, title FROM suppliers ORDER BY id")
                .query((row, number) -> new Purchasing.Supplier(row.getLong("id"), row.getString("title"))).list();
    }

    @Override
    public boolean send(long supplierId, String key) {
        return jdbc.sql("""
                INSERT INTO demo_supplier_requests (send_key, supplier_id, sent)
                SELECT :key, id, NOT demo_fail_first FROM suppliers WHERE id = :id
                ON CONFLICT (send_key) DO UPDATE SET sent = TRUE
                RETURNING sent
                """).param("key", key).param("id", supplierId).query(Boolean.class).single();
    }

    @Override
    public boolean accepts(long supplierId, long orderId) {
        return jdbc.sql("SELECT demo_accepts FROM suppliers WHERE id = :id").param("id", supplierId)
                .query(Boolean.class).optional().orElseThrow(() -> Problem.missing("Не получен ответ поставщика."));
    }
}
