package fastfood.inventory.domain;

import fastfood.shared.Problem;
import fastfood.shared.Quantities;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public record StockItem(long id, String title, String unit, BigDecimal minimum, long version, List<Batch> batches) {
    public record Batch(long id, LocalDate expiresOn, BigDecimal remaining) {
        public boolean expiredOn(LocalDate today) {
            return expiresOn.isBefore(today);
        }
    }

    public record Change(long batchId, BigDecimal quantity, BigDecimal remaining) {}

    public StockItem {
        batches = batches.stream().sorted(Comparator.comparing(Batch::expiresOn).thenComparingLong(Batch::id)).toList();
    }

    public BigDecimal available(LocalDate today) {
        return batches.stream().filter(batch -> !batch.expiredOn(today))
                .map(Batch::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean needsPurchase(BigDecimal available) {
        return available.compareTo(minimum) < 0;
    }

    public BigDecimal expired(LocalDate today) {
        return batches.stream().filter(batch -> batch.expiredOn(today))
                .map(Batch::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public List<Change> consume(BigDecimal quantity, LocalDate today) {
        Quantities.check(quantity, unit, false);
        if (available(today).compareTo(quantity) < 0) {
            throw Problem.conflict("Годного запаса не хватает для списания.");
        }
        List<Change> changes = new ArrayList<>();
        BigDecimal left = quantity;
        for (Batch batch : batches) {
            if (left.signum() == 0) {
                break;
            }
            if (batch.expiredOn(today) || batch.remaining().signum() == 0) {
                continue;
            }
            if (Quantities.fractionalPieces(batch.remaining(), unit)) {
                throw Problem.conflict("В партии №" + batch.id()
                        + " записан дробный остаток. Исправьте его через инвентаризацию.");
            }
            BigDecimal used = batch.remaining().min(left);
            changes.add(new Change(batch.id(), used, batch.remaining().subtract(used)));
            left = left.subtract(used);
        }
        return changes;
    }

    public List<Change> writeOffExpired(LocalDate today) {
        return batches.stream().filter(batch -> batch.expiredOn(today) && batch.remaining().signum() > 0)
                .map(batch -> new Change(batch.id(), batch.remaining(), BigDecimal.ZERO)).toList();
    }

    public Batch batch(long batchId) {
        return batches.stream().filter(batch -> batch.id() == batchId).findFirst()
                .orElseThrow(() -> Problem.missing("Партия не найдена у этого продукта."));
    }

    public Change reconcile(long batchId, long countedVersion, BigDecimal quantity) {
        if (version != countedVersion) {
            throw Problem.conflict("После подсчёта запас изменился. Зафиксируйте новый подсчёт.");
        }
        Quantities.check(quantity, unit, true);
        Batch batch = batch(batchId);
        return new Change(batchId, quantity.subtract(batch.remaining()), quantity);
    }
}
