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
    private final List<String> sendKeys = new ArrayList<>();
    private final TestStore store = new TestStore();
    private final List<WarehousePort.ShipmentLine> receipts = new ArrayList<>();

    @Test
    void failedSendCanBeRetriedWithTheSameKeyOnlyUntilSuccess() {
        Purchasing purchasing = purchasing(true);
        long id = purchasing.create(3, null, null);
        assertThrows(Problem.class, () -> purchasing.advance(id, SEND));
        assertTrue(sendKeys.isEmpty());
        purchasing.putLine(id, 2, BigDecimal.TWO);
        purchasing.advance(id, SEND);
        Purchasing.Summary failed = purchasing.details(id).order();
        assertEquals(SupplyOrder.Status.SEND_FAILED, failed.status());
        assertNull(failed.deliveryStatus());
        assertThrows(Problem.class, () -> purchasing.advance(id, REPLY));
        assertThrows(Problem.class, () -> purchasing.removeLine(id, 2));

        purchasing.advance(id, SEND);
        assertEquals(SupplyOrder.Status.SENT, purchasing.details(id).order().status());
        assertEquals(Delivery.Status.EXPECTED, purchasing.details(id).order().deliveryStatus());
        purchasing.advance(id, SEND);
        purchasing.advance(id, REPLY);
        purchasing.advance(id, DISPATCH);
        purchasing.advance(id, SEND);
        assertEquals(Delivery.Status.DISPATCHED, purchasing.details(id).order().deliveryStatus());
        assertEquals(List.of(failed.sendKey(), failed.sendKey()), sendKeys);
    }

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
        assertThrows(Problem.class, () -> purchasing.advance(id, REQUEST_RETURN));
        assertThrows(Problem.class, () -> purchasing.reject(id, "  "));
        purchasing.reject(id, " Повреждена упаковка ");
        assertEquals(Delivery.Status.REJECTED, purchasing.details(id).order().deliveryStatus());
        assertThrows(Problem.class, () -> purchasing.reject(id, "Другая причина"));
        assertThrows(Problem.class, () -> purchasing.inspect(id, true, Map.of(1L, LocalDate.now(CLOCK))));
        assertThrows(Problem.class, () -> purchasing.advance(id, ACCEPT));
        purchasing.advance(id, REQUEST_RETURN);
        purchasing.advance(id, CONFIRM_RETURN);

        assertEquals("Повреждена упаковка", purchasing.details(id).order().rejectionReason());
        assertEquals(Delivery.Status.RETURNED, purchasing.details(id).order().deliveryStatus());
        assertTrue(receipts.isEmpty());
    }

    @Test
    void pieceProductsCannotBeOrderedInFractions() {
        Purchasing purchasing = purchasing(true);
        assertThrows(Problem.class, () -> purchasing.create(1, 3L, new BigDecimal("1.5")));
        assertNull(store.order);

        long id = purchasing.create(1, null, null);
        assertThrows(Problem.class, () -> purchasing.putLine(id, 3, new BigDecimal("0.5")));
        assertTrue(purchasing.details(id).lines().isEmpty());
        purchasing.putLine(id, 3, new BigDecimal("2.000"));
        assertEquals(new BigDecimal("2.000"), purchasing.details(id).lines().getFirst().quantity());
        purchasing.putLine(id, 2, new BigDecimal("0.5"));
        assertEquals(new BigDecimal("0.5"), purchasing.details(id).lines().getFirst().quantity());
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
                return List.of(new Purchasing.Supplier(1, "Поставщик"), new Purchasing.Supplier(3, "Вектор"));
            }

            @Override
            public boolean send(long supplierId, String key) {
                boolean retry = sendKeys.contains(key);
                sendKeys.add(key);
                return supplierId != 3 || retry;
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
        public String productUnit(long productId) {
            return productId == 3 ? "шт." : "кг";
        }

        @Override
        public void putLine(long id, long productId, BigDecimal quantity) {
            line = new Purchasing.Line(1, productId, productId == 3 ? "Булочки" : "Куриное филе",
                    productUnit(productId), quantity, null);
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
