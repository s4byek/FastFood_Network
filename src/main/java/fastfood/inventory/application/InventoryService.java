package fastfood.inventory.application;

import fastfood.inventory.domain.StockItem;
import fastfood.shared.Problem;
import fastfood.shared.Quantities;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryService.class);

    public record StockView(long id, String title, String unit, BigDecimal minimum, long version,
                            BigDecimal available, BigDecimal expired, boolean needsPurchase,
                            List<StockItem.Batch> batches) {}

    public record ReceiptLine(long sourceLineId, long productId, LocalDate expiresOn, BigDecimal quantity) {}

    public record Movement(BigDecimal quantity, List<StockItem.Change> batches) {}

    private final StockRepository repository;
    private final Clock clock;

    public InventoryService(StockRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<StockView> stock() {
        LocalDate today = LocalDate.now(clock);
        return repository.list().stream().map(item -> {
            BigDecimal available = item.available(today);
            return new StockView(item.id(), item.title(), item.unit(), item.minimum(), item.version(),
                    available, item.expired(today), available.compareTo(item.minimum()) <= 0, item.batches());
        }).toList();
    }

    @Transactional
    public Movement consume(long productId, BigDecimal quantity) {
        StockItem item = repository.lock(productId);
        LocalDate today = LocalDate.now(clock);
        List<StockItem.Change> changes = item.consume(quantity, today);
        repository.saveChanges(productId, changes);
        LOG.info("Расход по FEFO: продукт {}, количество {}, партий {}", productId, quantity, changes.size());
        logCriticalStock(item, today, quantity.negate());
        return new Movement(quantity, changes);
    }

    @Transactional
    public Movement writeOff(long productId) {
        StockItem item = repository.lock(productId);
        List<StockItem.Change> changes = item.writeOffExpired(LocalDate.now(clock));
        repository.saveChanges(productId, changes);
        BigDecimal total = changes.stream().map(StockItem.Change::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!changes.isEmpty()) {
            LOG.info("Списана просрочка: продукт {}, количество {}, партий {}", productId, total, changes.size());
        }
        return new Movement(total, changes);
    }

    public List<StockRepository.Count> counts(long productId) {
        return repository.counts(productId);
    }

    @Transactional
    public long count(long productId, long batchId, BigDecimal quantity) {
        Quantities.check(quantity, true);
        StockItem item = repository.lock(productId);
        item.batch(batchId);
        return repository.recordCount(batchId, item.version(), quantity);
    }

    @Transactional
    public void applyCount(long countId) {
        StockRepository.Count count = repository.lockCount(countId);
        if (count.applied()) {
            return;
        }
        StockItem item = repository.lock(count.productId());
        StockItem.Change change = item.reconcile(count.batchId(), count.stockVersion(), count.quantity());
        repository.saveChanges(item.id(), change.quantity().signum() == 0 ? List.of() : List.of(change));
        repository.markCountApplied(countId);
        LOG.info("Подсчёт {} применён к партии {}, изменение {}", countId, count.batchId(), change.quantity());
        LocalDate today = LocalDate.now(clock);
        if (!item.batch(count.batchId()).expiredOn(today)) {
            logCriticalStock(item, today, change.quantity());
        }
    }

    @Transactional
    public void receive(List<ReceiptLine> lines) {
        LocalDate today = LocalDate.now(clock);
        for (ReceiptLine line : lines.stream().sorted(Comparator.comparingLong(ReceiptLine::productId)).toList()) {
            repository.lock(line.productId());
            if (repository.received(line.sourceLineId())) {
                continue;
            }
            Quantities.check(line.quantity(), false);
            if (line.expiresOn() == null || line.expiresOn().isBefore(today)) {
                throw Problem.conflict("Нельзя оприходовать партию с истёкшим или неуказанным сроком годности.");
            }
            repository.receive(line.productId(), line.sourceLineId(), line.expiresOn(), line.quantity());
        }
    }

    private void logCriticalStock(StockItem item, LocalDate today, BigDecimal difference) {
        BigDecimal before = item.available(today);
        BigDecimal after = before.add(difference);
        if (before.compareTo(item.minimum()) > 0 && after.compareTo(item.minimum()) <= 0) {
            LOG.info("CriticalStockLevelReached: продукт {}, годный остаток {}, порог {}", item.id(), after, item.minimum());
        }
    }
}
