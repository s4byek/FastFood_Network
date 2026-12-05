package fastfood.analytics;

import fastfood.shared.Problem;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ProjectionWorker {
    private static final Logger LOG = LoggerFactory.getLogger(ProjectionWorker.class);
    private final OrderFacts facts;
    private final ClickHouseReport clickHouse;
    private boolean waitingForClickHouse;

    public ProjectionWorker(OrderFacts facts, ClickHouseReport clickHouse) {
        this.facts = facts;
        this.clickHouse = clickHouse;
    }

    @Scheduled(fixedDelayString = "${ff.projection-interval-ms}")
    public synchronized void exportPending() {
        try {
            sendNextBatch();
        } catch (Problem error) {
            if (!waitingForClickHouse) {
                LOG.warn("Выгрузка заказов отложена. {}", error.getMessage());
            }
            waitingForClickHouse = true;
        }
    }

    public synchronized int replay() {
        int queued = facts.requeue();
        sendNextBatch();
        return queued;
    }

    private void sendNextBatch() {
        List<OrderFacts.Fact> batch = facts.pendingBatch();
        if (batch.isEmpty()) {
            return;
        }
        clickHouse.insert(batch);
        facts.markExported(batch);
        waitingForClickHouse = false;
        LOG.info("В ClickHouse отправлено выданных заказов — {}", batch.size());
    }
}
