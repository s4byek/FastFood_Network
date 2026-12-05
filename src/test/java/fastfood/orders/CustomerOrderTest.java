package fastfood.orders;

import fastfood.shared.Problem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CustomerOrderTest {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    private static final CustomerOrder.MenuItem BURGER = new CustomerOrder.MenuItem(1, "Чизбургер",
            new BigDecimal("249.00"));
    private static final CustomerOrder.MenuItem FRIES = new CustomerOrder.MenuItem(2, "Картофель фри",
            new BigDecimal("139.00"));

    @Test
    void acceptsOnlyANonemptyDraftAndFixesTheCurrentPrice() {
        CustomerOrder order = draft();
        assertThrows(Problem.class, () -> order.place(List.of(BURGER)));
        order.putLine(BURGER, 2);
        CustomerOrder.MenuItem currentPrice = new CustomerOrder.MenuItem(1, "Чизбургер", new BigDecimal("259.00"));
        order.place(List.of(currentPrice));

        assertEquals(CustomerOrder.Status.PLACED, order.status());
        assertEquals(new BigDecimal("518.00"), order.total());
        assertThrows(Problem.class, () -> order.putLine(BURGER, 3));
        assertThrows(Problem.class, () -> order.removeLine(BURGER.id()));
    }

    @Test
    void becomesReadyAfterAllLinesAndKeepsTheFirstIssueTime() {
        CustomerOrder order = draft();
        order.putLine(BURGER, 1);
        order.putLine(FRIES, 2);
        order.place(List.of(BURGER, FRIES));
        assertThrows(Problem.class, () -> order.prepareLine(BURGER.id()));
        order.startCooking();
        order.prepareLine(BURGER.id());

        assertEquals(CustomerOrder.Status.COOKING, order.status());
        assertFalse(order.prepareLine(BURGER.id()));
        assertThrows(Problem.class, () -> order.issue(NOW));
        assertThrows(Problem.class, order::cancel);
        order.prepareLine(FRIES.id());
        assertEquals(CustomerOrder.Status.READY, order.status());
        assertTrue(order.issue(NOW));
        assertFalse(order.issue(NOW.plusSeconds(5)));
        assertEquals(NOW, order.issuedAt());
        assertEquals(CustomerOrder.Status.COMPLETED, order.status());
    }

    @Test
    void anOrderWaitingForTheKitchenCanBeCancelled() {
        CustomerOrder order = draft();
        order.putLine(BURGER, 1);
        order.place(List.of(BURGER));

        assertTrue(order.cancel());
        assertFalse(order.cancel());
        assertThrows(Problem.class, order::startCooking);
        assertEquals(CustomerOrder.Status.CANCELLED, order.status());
        assertNull(order.issuedAt());
    }

    private CustomerOrder draft() {
        return new CustomerOrder(1, CustomerOrder.Status.DRAFT, NOW, null, List.of());
    }
}
