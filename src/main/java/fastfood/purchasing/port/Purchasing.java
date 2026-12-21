package fastfood.purchasing.port;

import fastfood.purchasing.domain.Delivery;
import fastfood.purchasing.domain.SupplyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface Purchasing {
    enum Action { SEND, REPLY, DISPATCH, ARRIVE, ACCEPT, REQUEST_RETURN, CONFIRM_RETURN }

    record Supplier(long id, String title) {}

    record Line(long id, long productId, String title, String unit, BigDecimal quantity, LocalDate expiresOn) {}

    record Summary(long id, long supplierId, String supplier, Instant createdAt, SupplyOrder.Status status,
                   Delivery.Status deliveryStatus, String sendKey, String rejectionReason) {}

    record Details(Summary order, List<Line> lines) {}

    List<Supplier> suppliers();

    List<Summary> list();

    Details details(long id);

    long create(long supplierId, Long productId, BigDecimal quantity);

    void putLine(long id, long productId, BigDecimal quantity);

    void removeLine(long id, long productId);

    void advance(long id, Action action);

    void reject(long id, String reason);

    void inspect(long id, boolean suitable, Map<Long, LocalDate> expirations);
}
