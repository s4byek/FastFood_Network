package fastfood.purchasing.port;

import fastfood.purchasing.domain.Delivery;
import fastfood.purchasing.domain.SupplyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface PurchaseStore {
    record Purchase(SupplyOrder order, Delivery delivery, String supplier, Instant createdAt) {
        public Purchasing.Summary summary() {
            return new Purchasing.Summary(order.id(), order.supplierId(), supplier, createdAt, order.status(),
                    delivery == null ? null : delivery.status(), order.sendKey(),
                    delivery == null ? null : delivery.rejectionReason());
        }
    }

    long create(long supplierId);

    Purchase load(long id, boolean forUpdate);

    List<Purchasing.Summary> list();

    List<Purchasing.Line> lines(long id);

    String productUnit(long productId);

    void putLine(long id, long productId, BigDecimal quantity);

    void removeLine(long id, long productId);

    void setExpiration(long lineId, LocalDate expiresOn);

    void save(SupplyOrder order, Delivery delivery);
}
