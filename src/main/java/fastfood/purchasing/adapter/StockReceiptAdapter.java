package fastfood.purchasing.adapter;

import fastfood.inventory.application.InventoryService;
import fastfood.purchasing.port.WarehousePort;

import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class StockReceiptAdapter implements WarehousePort {
    private final InventoryService inventory;

    public StockReceiptAdapter(InventoryService inventory) {
        this.inventory = inventory;
    }

    @Override
    public void receive(List<ShipmentLine> lines) {
        inventory.receive(lines.stream().map(line -> new InventoryService.ReceiptLine(
                line.lineId(), line.productId(), line.expiresOn(), line.quantity())).toList());
    }
}
