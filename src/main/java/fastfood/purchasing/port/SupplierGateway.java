package fastfood.purchasing.port;

import java.util.List;

public interface SupplierGateway {
    List<Purchasing.Supplier> suppliers();

    boolean accepts(long supplierId, long orderId);
}
