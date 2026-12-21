package fastfood.inventory.application;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiryJob {
    private final InventoryService inventory;

    public ExpiryJob(InventoryService inventory) {
        this.inventory = inventory;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${ff.expiry-cron:0 0 0 * * *}", zone = "${ff.restaurant-zone}")
    public void writeOffExpired() {
        for (var item : inventory.stock()) {
            if (item.expired().signum() > 0) {
                inventory.writeOff(item.id());
            }
        }
    }
}
