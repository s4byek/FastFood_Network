package fastfood.purchasing.port;

import java.util.List;

public interface SupplierGateway {
    List<Purchasing.Supplier> suppliers();

    boolean send(long supplierId, String key);

    boolean accepts(long supplierId, long orderId);
}
