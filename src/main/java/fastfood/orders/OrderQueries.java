package fastfood.orders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderQueries {
    public record OrderView(long id, CustomerOrder.Status status, Instant createdAt, Instant issuedAt,
                            BigDecimal total, List<CustomerOrder.Line> lines, List<OrderStore.HistoryEntry> history) {}

    private final OrderStore store;

    public OrderQueries(OrderStore store) {
        this.store = store;
    }

    public List<CustomerOrder.MenuItem> menu() {
        return store.menu();
    }

    public List<OrderStore.OrderSummary> list() {
        return store.list();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderView details(long id) {
        CustomerOrder order = store.load(id, false);
        return new OrderView(id, order.status(), order.createdAt(), order.issuedAt(), order.total(),
                order.lines(), store.history(id));
    }
}
