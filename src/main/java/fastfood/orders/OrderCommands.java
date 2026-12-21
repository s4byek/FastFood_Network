package fastfood.orders;

import fastfood.shared.Problem;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderCommands {
    private static final Logger LOG = LoggerFactory.getLogger(OrderCommands.class);
    private final OrderStore store;
    private final Clock clock;

    public OrderCommands(OrderStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public long create() {
        long id = store.create();
        store.log(id, "Черновик создан");
        LOG.info("Заказ {}: создан черновик", id);
        return id;
    }

    public void putLine(long id, long menuItemId, int quantity) {
        CustomerOrder order = store.load(id, true);
        CustomerOrder.MenuItem item = store.menu().stream().filter(entry -> entry.id() == menuItemId)
                .findFirst().orElseThrow(() -> Problem.missing("Такого блюда пока нет в меню."));
        order.putLine(item, quantity);
        save(order, item.title() + " × " + quantity);
    }

    public void removeLine(long id, long menuItemId) {
        CustomerOrder order = store.load(id, true);
        order.removeLine(menuItemId);
        save(order, "Позиция удалена");
    }

    public void place(long id) {
        CustomerOrder order = store.load(id, true);
        order.place(store.menu());
        save(order, "Заказ передан на кухню");
    }

    public void start(long id) {
        CustomerOrder order = store.load(id, true);
        order.startCooking();
        save(order, "Приготовление начато");
    }

    public void prepare(long id, long menuItemId) {
        CustomerOrder order = store.load(id, true);
        if (order.prepareLine(menuItemId)) {
            save(order, order.status() == CustomerOrder.Status.READY ? "Заказ готов" : "Позиция готова");
        }
    }

    public void issue(long id) {
        CustomerOrder order = store.load(id, true);
        if (order.issue(clock.instant())) {
            save(order, "Заказ выдан");
            store.addIssuedFact(order);
        }
    }

    public void cancel(long id) {
        CustomerOrder order = store.load(id, true);
        if (order.cancel()) {
            save(order, "Заказ отменён");
        }
    }

    private void save(CustomerOrder order, String event) {
        store.save(order);
        store.log(order.id(), event);
        LOG.info("Заказ {}: {}", order.id(), event);
    }
}
