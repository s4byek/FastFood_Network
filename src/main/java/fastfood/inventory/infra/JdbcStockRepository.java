package fastfood.inventory.infra;

import fastfood.inventory.application.StockRepository;
import fastfood.inventory.domain.StockItem;
import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcStockRepository implements StockRepository {
    private record Product(long id, String title, String unit, BigDecimal minimum, long version) {}

    private final JdbcClient jdbc;

    public JdbcStockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<StockItem> list() {
        return jdbc.sql("SELECT * FROM products ORDER BY id").query(this::product).list().stream()
                .map(this::loadBatches).toList();
    }

    @Override
    public StockItem lock(long productId) {
        Product product = jdbc.sql("SELECT * FROM products WHERE id = :id FOR UPDATE")
                .param("id", productId).query(this::product).optional()
                .orElseThrow(() -> Problem.missing("Продукт не найден."));
        return loadBatches(product);
    }

    @Override
    public List<Entry> movements(long productId) {
        return jdbc.sql("""
                SELECT m.* FROM stock_movements m JOIN stock_batches b ON b.id = m.batch_id
                WHERE b.product_id = :product ORDER BY m.id DESC
                """).param("product", productId).query((row, number) -> new Entry(row.getLong("id"),
                row.getLong("batch_id"), Kind.valueOf(row.getString("kind")), row.getBigDecimal("delta"),
                row.getBigDecimal("remaining"), row.getTimestamp("created_at").toInstant())).list();
    }

    @Override
    public void saveChanges(long productId, Kind kind, List<StockItem.Change> changes) {
        for (StockItem.Change change : changes) {
            int updated = jdbc.sql("UPDATE stock_batches SET remaining = :remaining WHERE id = :id AND product_id = :product")
                    .param("id", change.batchId()).param("remaining", change.remaining()).param("product", productId).update();
            if (updated != 1) {
                throw Problem.conflict("Не удалось обновить остаток партии.");
            }
            BigDecimal delta = kind == Kind.ADJUSTMENT ? change.quantity() : change.quantity().negate();
            jdbc.sql("""
                    INSERT INTO stock_movements (batch_id, kind, delta, remaining)
                    VALUES (:batch, :kind, :delta, :remaining)
                    """).param("batch", change.batchId()).param("kind", kind.name())
                    .param("delta", delta).param("remaining", change.remaining()).update();
        }
        if (!changes.isEmpty()) {
            increaseVersion(productId);
        }
    }

    @Override
    public boolean received(long sourceLineId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM stock_batches WHERE source_line_id = :line)")
                .param("line", sourceLineId).query(Boolean.class).single();
    }

    @Override
    public void receive(long productId, long sourceLineId, LocalDate expiresOn, BigDecimal quantity) {
        int added = jdbc.sql("""
                INSERT INTO stock_batches (product_id, source_line_id, expires_on, remaining)
                VALUES (:product, :line, :expires, :qty) ON CONFLICT (source_line_id) DO NOTHING
                """).param("product", productId).param("line", sourceLineId).param("expires", expiresOn)
                .param("qty", quantity).update();
        if (added == 1) {
            increaseVersion(productId);
        }
    }

    @Override
    public long recordCount(long batchId, long stockVersion, BigDecimal quantity) {
        return jdbc.sql("""
                INSERT INTO inventory_counts (batch_id, stock_version, quantity)
                VALUES (:batch, :version, :qty) RETURNING id
                """).param("batch", batchId).param("version", stockVersion).param("qty", quantity)
                .query(Long.class).single();
    }

    @Override
    public List<Count> counts(long productId) {
        return jdbc.sql("""
                SELECT c.*, b.product_id FROM inventory_counts c JOIN stock_batches b ON b.id = c.batch_id
                WHERE b.product_id = :id ORDER BY c.id DESC
                """).param("id", productId).query(this::count).list();
    }

    @Override
    public Count lockCount(long id) {
        return jdbc.sql("""
                SELECT c.*, b.product_id FROM inventory_counts c JOIN stock_batches b ON b.id = c.batch_id
                WHERE c.id = :id FOR UPDATE OF c
                """).param("id", id).query(this::count).optional()
                .orElseThrow(() -> Problem.missing("Подсчёт не найден."));
    }

    @Override
    public void markCountApplied(long id) {
        jdbc.sql("UPDATE inventory_counts SET applied_at = CURRENT_TIMESTAMP WHERE id = :id").param("id", id).update();
    }

    private StockItem loadBatches(Product product) {
        List<StockItem.Batch> batches = jdbc.sql("SELECT id, expires_on, remaining FROM stock_batches WHERE product_id = :id")
                .param("id", product.id()).query((row, number) -> new StockItem.Batch(row.getLong("id"),
                        row.getObject("expires_on", LocalDate.class), row.getBigDecimal("remaining"))).list();
        return new StockItem(product.id(), product.title(), product.unit(), product.minimum(), product.version(), batches);
    }

    private void increaseVersion(long id) {
        jdbc.sql("UPDATE products SET version = version + 1 WHERE id = :id").param("id", id).update();
    }

    private Product product(ResultSet row, int number) throws SQLException {
        return new Product(row.getLong("id"), row.getString("title"), row.getString("unit"),
                row.getBigDecimal("minimum"), row.getLong("version"));
    }

    private Count count(ResultSet row, int number) throws SQLException {
        return new Count(row.getLong("id"), row.getLong("product_id"), row.getLong("batch_id"),
                row.getLong("stock_version"), row.getBigDecimal("quantity"), row.getObject("applied_at") != null);
    }
}
