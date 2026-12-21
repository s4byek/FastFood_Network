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
    void requiresPurchaseOnlyBelowTheMinimum() {
        assertFalse(stock.needsPurchase(new BigDecimal("2.001")));
        assertFalse(stock.needsPurchase(new BigDecimal("2.000")));
        assertTrue(stock.needsPurchase(new BigDecimal("1.999")));
    }

    @Test
    void writesOffOnlyPositiveBalancesAfterTheLastValidDay() {
        var item = new StockItem(1, "Картофель", "кг", BigDecimal.TWO, 4, List.of(
                new StockItem.Batch(1, TODAY, BigDecimal.ONE),
                new StockItem.Batch(2, TODAY.plusDays(2), BigDecimal.ONE),
                new StockItem.Batch(3, TODAY.minusDays(1), BigDecimal.ZERO)));
        assertTrue(item.writeOffExpired(TODAY).isEmpty());
        assertFalse(item.needsPurchase(item.available(TODAY)));

        LocalDate tomorrow = TODAY.plusDays(1);
        assertEquals(List.of(new StockItem.Change(1, BigDecimal.ONE, BigDecimal.ZERO)),
                item.writeOffExpired(tomorrow));
        assertTrue(item.needsPurchase(item.available(tomorrow)));
    }

    @Test
    void correctionRecordsTheSignedDifference() {
        assertEquals(BigDecimal.ONE, stock.reconcile(1, 4, BigDecimal.valueOf(4)).quantity());
        assertEquals(BigDecimal.ZERO, stock.reconcile(1, 4, BigDecimal.valueOf(3)).quantity());
        assertEquals(BigDecimal.ONE.negate(), stock.reconcile(1, 4, BigDecimal.TWO).quantity());
    }

    @Test
    void usesOnlyACountOfTheCurrentVersion() {
        assertThrows(Problem.class, () -> stock.reconcile(2, 3, BigDecimal.ONE));
        assertEquals(new StockItem.Change(2, BigDecimal.valueOf(-3), BigDecimal.ONE),
                stock.reconcile(2, 4, BigDecimal.ONE));
    }

    @Test
    void pieceProductsRequireWholeConsumptionAndCounts() {
        var buns = new StockItem(3, "Булочки", "шт.", BigDecimal.ONE, 4,
                List.of(new StockItem.Batch(5, TODAY.plusDays(2), BigDecimal.TEN)));

        assertThrows(Problem.class, () -> buns.consume(new BigDecimal("0.5"), TODAY));
        assertThrows(Problem.class, () -> buns.reconcile(5, 4, new BigDecimal("8.5")));
        assertEquals(new BigDecimal("8.000"), buns.consume(new BigDecimal("2.000"), TODAY).getFirst().remaining());
        assertEquals(BigDecimal.ZERO, buns.reconcile(5, 4, BigDecimal.ZERO).remaining());
        assertEquals(new BigDecimal("2.5"), stock.consume(new BigDecimal("0.5"), TODAY).getFirst().remaining());
    }

    @Test
    void fractionalOldPieceBatchCanBeCorrectedBeforeConsumption() {
        var buns = new StockItem(3, "Булочки", "шт.", BigDecimal.ONE, 4, List.of(
                new StockItem.Batch(5, TODAY, new BigDecimal("1.5")),
                new StockItem.Batch(6, TODAY.plusDays(2), new BigDecimal("2.5"))));

        Problem error = assertThrows(Problem.class, () -> buns.consume(BigDecimal.TWO, TODAY));
        assertEquals(409, error.status());
        assertTrue(error.getMessage().contains("инвентаризац"));
        assertEquals(new BigDecimal("0.5"), buns.reconcile(5, 4, BigDecimal.TWO).quantity());
    }
}
