package fastfood.inventory.domain;

import fastfood.shared.Problem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StockItemTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private final StockItem stock = new StockItem(1, "Картофель", "кг", BigDecimal.TWO, 4, List.of(
            new StockItem.Batch(2, TODAY.plusDays(2), BigDecimal.valueOf(4)),
            new StockItem.Batch(1, TODAY, BigDecimal.valueOf(3)),
            new StockItem.Batch(3, TODAY.minusDays(1), BigDecimal.ONE)));

    @Test
    void takesTheEarliestEligibleBatchFirst() {
        var changes = stock.consume(BigDecimal.valueOf(5), TODAY);

        assertEquals(BigDecimal.valueOf(7), stock.available(TODAY));
        assertEquals(List.of(
                new StockItem.Change(1, BigDecimal.valueOf(3), BigDecimal.ZERO),
                new StockItem.Change(2, BigDecimal.TWO, BigDecimal.TWO)), changes);
    }

    @Test
    void refusesToCoverAShortageWithExpiredStock() {
        assertThrows(Problem.class, () -> stock.consume(BigDecimal.valueOf(8), TODAY));
        assertEquals(BigDecimal.ONE, stock.expired(TODAY));
        assertEquals(List.of(new StockItem.Change(3, BigDecimal.ONE, BigDecimal.ZERO)),
                stock.writeOffExpired(TODAY));
    }

    @Test
    void usesOnlyACountOfTheCurrentVersion() {
        assertThrows(Problem.class, () -> stock.reconcile(2, 3, BigDecimal.ONE));
        assertEquals(new StockItem.Change(2, BigDecimal.valueOf(-3), BigDecimal.ONE),
                stock.reconcile(2, 4, BigDecimal.ONE));
    }
}
