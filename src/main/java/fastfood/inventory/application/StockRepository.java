package fastfood.inventory.application;

import fastfood.inventory.domain.StockItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface StockRepository {
    enum Kind { FEFO, EXPIRED, ADJUSTMENT }

    record Entry(long id, long batchId, Kind kind, BigDecimal delta, BigDecimal remaining, Instant createdAt) {}

    record Count(long id, long productId, long batchId, long stockVersion, BigDecimal quantity, boolean applied) {}

    List<StockItem> list();

    StockItem lock(long productId);

    List<Entry> movements(long productId);

    void saveChanges(long productId, Kind kind, List<StockItem.Change> changes);

    boolean received(long sourceLineId);

    void receive(long productId, long sourceLineId, LocalDate expiresOn, BigDecimal quantity);

    long recordCount(long batchId, long stockVersion, BigDecimal quantity);

    List<Count> counts(long productId);

    Count lockCount(long id);

    void markCountApplied(long id);
}
