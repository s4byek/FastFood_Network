package fastfood.purchasing.application;

import fastfood.purchasing.domain.Delivery;
import fastfood.purchasing.domain.SupplyOrder;
import fastfood.purchasing.port.PurchaseStore;
import fastfood.purchasing.port.Purchasing;
import fastfood.purchasing.port.SupplierGateway;
import fastfood.purchasing.port.WarehousePort;
import fastfood.shared.Problem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static fastfood.purchasing.port.Purchasing.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class PurchasingServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);
    private final TestStore store = new TestStore();
    private final List<WarehousePort.ShipmentLine> receipts = new ArrayList<>();

    @Test
    void refusalCancelsTheExpectedDelivery() {
        Purchasing purchasing = purchasing(false);
        long id = purchasing.create(1, 2L, BigDecimal.TWO);
        purchasing.advance(id, SEND);
        assertEquals(Delivery.Status.EXPECTED, purchasing.details(id).order().deliveryStatus());
        assertThrows(Problem.class, () -> purchasing.advance(id, DISPATCH));
        purchasing.advance(id, REPLY);

        assertEquals(SupplyOrder.Status.REJECTED, purchasing.details(id).order().status());
        assertEquals(Delivery.Status.CANCELLED, purchasing.details(id).order().deliveryStatus());
        assertTrue(receipts.isEmpty());
    }

    @Test
    void acceptedDeliveryCallsTheWarehouseOnce() {
        Purchasing purchasing = purchasing(true);
        long id = arrive(purchasing);
        LocalDate expiration = LocalDate.now(CLOCK).plusDays(2);
        purchasing.inspect(id, true, Map.of(1L, expiration));
        purchasing.advance(id, ACCEPT);
        purchasing.advance(id, ACCEPT);

        assertEquals(Delivery.Status.ACCEPTED, purchasing.details(id).order().deliveryStatus());
        assertEquals(List.of(new WarehousePort.ShipmentLine(1, 2, expiration, BigDecimal.TWO)), receipts);
    }

    @Test
    void failedInspectionLeadsToReturnWithoutAReceipt() {
        Purchasing purchasing = purchasing(true);
        long id = arrive(purchasing);
        purchasing.inspect(id, false, Map.of());
        assertThrows(Problem.class, () -> purchasing.advance(id, ACCEPT));
        purchasing.advance(id, REQUEST_RETURN);
        purchasing.advance(id, CONFIRM_RETURN);

        assertEquals(Delivery.Status.RETURNED, purchasing.details(id).order().deliveryStatus());
        assertTrue(receipts.isEmpty());
    }

    private long arrive(Purchasing purchasing) {
        long id = purchasing.create(1, 2L, BigDecimal.TWO);
        for (Purchasing.Action action : List.of(SEND, REPLY, DISPATCH, ARRIVE)) {
            purchasing.advance(id, action);
        }
        return id;
    }

    private Purchasing purchasing(boolean accepted) {
        SupplierGateway supplier = new SupplierGateway() {
            @Override
            public List<Purchasing.Supplier> suppliers() {
                return List.of(new Purchasing.Supplier(1, "Поставщик"));
            }

            @Override
            public boolean accepts(long supplierId, long orderId) {
                return accepted;
            }
        };
        return new PurchasingService(store, supplier, receipts::addAll, CLOCK);
    }

    private static final class TestStore implements PurchaseStore {
        private SupplyOrder order;
        private Delivery delivery;
        private Purchasing.Line line;

        @Override
        public long create(long supplierId) {
            order = new SupplyOrder(1, supplierId, SupplyOrder.Status.DRAFT);
            return order.id();
        }

        @Override
        public Purchase load(long id, boolean forUpdate) {
            return new Purchase(order, delivery, "Поставщик", CLOCK.instant());
        }

        @Override
        public List<Purchasing.Summary> list() {
            return List.of(load(order.id(), false).summary());
        }

        @Override
        public List<Purchasing.Line> lines(long id) {
            return line == null ? List.of() : List.of(line);
        }

        @Override
        public void putLine(long id, long productId, BigDecimal quantity) {
            line = new Purchasing.Line(1, productId, "Куриное филе", "кг", quantity, null);
        }

        @Override
        public void removeLine(long id, long productId) {
            line = null;
        }

        @Override
        public void setExpiration(long lineId, LocalDate expiresOn) {
            line = new Purchasing.Line(line.id(), line.productId(), line.title(), line.unit(), line.quantity(), expiresOn);
        }

        @Override
        public void save(SupplyOrder order, Delivery delivery) {
            this.order = order;
            this.delivery = delivery;
        }
    }
}
