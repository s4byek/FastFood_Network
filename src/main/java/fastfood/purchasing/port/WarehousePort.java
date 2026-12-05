package fastfood.purchasing.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface WarehousePort {
    record ShipmentLine(long lineId, long productId, LocalDate expiresOn, BigDecimal quantity) {}

    void receive(List<ShipmentLine> lines);
}
