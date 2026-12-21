package fastfood.purchasing.adapter;

import fastfood.purchasing.port.Purchasing;
import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {
    public record Create(long supplierId, Long productId, BigDecimal quantity) {}
    public record Quantity(BigDecimal quantity) {}
    public record Rejection(String reason) {}
    public record Inspection(Boolean suitable, Map<Long, LocalDate> expirations) {}

    private final Purchasing purchasing;

    public PurchaseController(Purchasing purchasing) {
        this.purchasing = purchasing;
    }

    @GetMapping("/suppliers")
    public List<Purchasing.Supplier> suppliers() {
        return purchasing.suppliers();
    }

    @GetMapping
    public List<Purchasing.Summary> list() {
        return purchasing.list();
    }

    @GetMapping("/{id}")
    public Purchasing.Details details(@PathVariable long id) {
        return purchasing.details(id);
    }

    @PostMapping
    public Purchasing.Details create(@RequestBody Create body) {
        return purchasing.details(purchasing.create(body.supplierId(), body.productId(), body.quantity()));
    }

    @PutMapping("/{id}/lines/{product}")
    public Purchasing.Details putLine(@PathVariable long id, @PathVariable long product, @RequestBody Quantity body) {
        purchasing.putLine(id, product, body.quantity());
        return purchasing.details(id);
    }

    @DeleteMapping("/{id}/lines/{product}")
    public Purchasing.Details removeLine(@PathVariable long id, @PathVariable long product) {
        purchasing.removeLine(id, product);
        return purchasing.details(id);
    }

    @PostMapping("/{id}/inspection")
    public Purchasing.Details inspect(@PathVariable long id, @RequestBody Inspection body) {
        if (body.suitable() == null) {
            throw Problem.invalid("Укажите результат проверки.");
        }
        purchasing.inspect(id, body.suitable(), body.expirations());
        return purchasing.details(id);
    }

    @PostMapping("/{id}/reject")
    public Purchasing.Details reject(@PathVariable long id, @RequestBody Rejection body) {
        purchasing.reject(id, body.reason());
        return purchasing.details(id);
    }

    @PostMapping("/{id}/{action}")
    public Purchasing.Details advance(@PathVariable long id, @PathVariable String action) {
        Purchasing.Action command;
        try {
            command = Purchasing.Action.valueOf(action.replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw Problem.missing("Операция с закупкой не найдена.");
        }
        purchasing.advance(id, command);
        return purchasing.details(id);
    }
}
