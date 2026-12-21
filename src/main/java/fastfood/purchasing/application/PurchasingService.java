package fastfood.purchasing.application;

import fastfood.purchasing.domain.Delivery;
import fastfood.purchasing.domain.SupplyOrder;
import fastfood.purchasing.port.PurchaseStore;
import fastfood.purchasing.port.Purchasing;
import fastfood.purchasing.port.SupplierGateway;
import fastfood.purchasing.port.WarehousePort;
import fastfood.shared.Problem;
import fastfood.shared.Quantities;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchasingService implements Purchasing {
    private static final Logger LOG = LoggerFactory.getLogger(PurchasingService.class);
    private final PurchaseStore store;
    private final SupplierGateway supplierGateway;
    private final WarehousePort warehouse;
    private final Clock clock;

    public PurchasingService(PurchaseStore store, SupplierGateway supplierGateway, WarehousePort warehouse, Clock clock) {
        this.store = store;
        this.supplierGateway = supplierGateway;
        this.warehouse = warehouse;
        this.clock = clock;
    }

    @Override
    public List<Supplier> suppliers() {
        return supplierGateway.suppliers();
    }

    @Override
    public List<Summary> list() {
        return store.list();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(long id) {
        return new Details(store.load(id, false).summary(), store.lines(id));
    }

    @Override
    @Transactional
    public long create(long supplierId, Long productId, BigDecimal quantity) {
        if (supplierGateway.suppliers().stream().noneMatch(supplier -> supplier.id() == supplierId)) {
            throw Problem.missing("Поставщик не найден.");
        }
        if (productId != null) {
            Quantities.check(quantity, store.productUnit(productId), false);
        } else if (quantity != null) {
            throw Problem.invalid("Выберите продукт для указанного количества.");
        }
        long id = store.create(supplierId);
        if (productId != null) {
            store.putLine(id, productId, quantity);
        }
        return id;
    }

    @Override
    @Transactional
    public void putLine(long id, long productId, BigDecimal quantity) {
        Quantities.check(quantity, false);
        store.load(id, true).order().requireDraft();
        Quantities.check(quantity, store.productUnit(productId), false);
        store.putLine(id, productId, quantity);
    }

    @Override
    @Transactional
    public void removeLine(long id, long productId) {
        store.load(id, true).order().requireDraft();
        store.removeLine(id, productId);
    }

    @Override
    @Transactional
    public void advance(long id, Action action) {
        PurchaseStore.Purchase purchase = store.load(id, true);
        SupplyOrder order = purchase.order();
        Delivery delivery = purchase.delivery();

        if (action == Action.SEND) {
            List<Line> lines = store.lines(id);
            if (!order.needsSending(!lines.isEmpty())) {
                LOG.info("Заказ {} уже отправлен, ключ {}", id, order.sendKey());
                return;
            }
            for (Line line : lines) {
                Quantities.check(line.quantity(), line.unit(), false);
            }
            boolean retry = order.status() == SupplyOrder.Status.SEND_FAILED;
            boolean sent = supplierGateway.send(order.supplierId(), order.sendKey());
            order.recordSending(sent);
            store.save(order, sent ? new Delivery(Delivery.Status.EXPECTED, null) : null);
            if (sent) {
                LOG.info("Закупка {} отправлена поставщику {}, ключ {}, повтор {}", id, order.supplierId(),
                        order.sendKey(), retry);
            } else {
                LOG.warn("Сбой отправки закупки {} поставщику {}, ключ {}", id, order.supplierId(), order.sendKey());
            }
            return;
        }
        delivery = requireDelivery(delivery);
        switch (action) {
            case REPLY -> {
                order.requireWaitingForReply();
                boolean accepted = supplierGateway.accepts(order.supplierId(), id);
                order.respond(accepted);
                if (!accepted) {
                    delivery.cancelExpectation();
                }
            }
            case DISPATCH -> {
                order.requireConfirmed();
                delivery.dispatch();
            }
            case ARRIVE -> delivery.arrive();
            case ACCEPT -> {
                if (!delivery.accept()) {
                    return;
                }
                warehouse.receive(store.lines(id).stream().map(line -> new WarehousePort.ShipmentLine(
                        line.id(), line.productId(), line.expiresOn(), line.quantity())).toList());
            }
            case REQUEST_RETURN -> delivery.requestReturn();
            case CONFIRM_RETURN -> delivery.confirmReturn();
            default -> throw Problem.invalid("Операция недоступна на этом этапе.");
        }
        store.save(order, delivery);
        LOG.info("Закупка {}: операция {}, заказ {}, поставка {}", id, action, order.status(), delivery.status());
    }

    @Override
    @Transactional
    public void reject(long id, String reason) {
        PurchaseStore.Purchase purchase = store.load(id, true);
        Delivery delivery = requireDelivery(purchase.delivery());
        delivery.reject(reason);
        store.save(purchase.order(), delivery);
        LOG.info("Поставка {} отклонена, причина: {}", id, delivery.rejectionReason().replaceAll("\\R", " "));
    }

    @Override
    @Transactional
    public void inspect(long id, boolean suitable, Map<Long, LocalDate> expirations) {
        PurchaseStore.Purchase purchase = store.load(id, true);
        Delivery delivery = requireDelivery(purchase.delivery());
        delivery.inspect(suitable);
        if (suitable) {
            List<Line> lines = store.lines(id);
            if (expirations == null || expirations.size() != lines.size()) {
                throw Problem.invalid("Укажите срок годности каждой позиции поставки.");
            }
            LocalDate today = LocalDate.now(clock);
            for (Line line : lines) {
                LocalDate date = expirations.get(line.id());
                if (date == null || date.isBefore(today)) {
                    throw Problem.invalid("Проверьте срок годности продукта «" + line.title() + "».");
                }
            }
            for (Line line : lines) {
                store.setExpiration(line.id(), expirations.get(line.id()));
            }
        }
        store.save(purchase.order(), delivery);
        LOG.info("Проверка поставки {}: {}", id, delivery.status());
    }

    private Delivery requireDelivery(Delivery delivery) {
        if (delivery == null) {
            throw Problem.conflict("Сначала отправьте заказ поставщику.");
        }
        return delivery;
    }
}
