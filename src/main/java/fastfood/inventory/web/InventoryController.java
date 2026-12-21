package fastfood.inventory.web;

import fastfood.inventory.application.InventoryService;
import fastfood.inventory.application.StockRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stock")
public class InventoryController {
    public record Quantity(BigDecimal quantity) {}
    public record CountRequest(long batchId, BigDecimal quantity) {}

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping
    public List<InventoryService.StockView> stock() {
        return inventory.stock();
    }

    @GetMapping("/{product}/movements")
    public List<StockRepository.Entry> movements(@PathVariable long product) {
        return inventory.movements(product);
    }

    @GetMapping("/{product}/counts")
    public List<StockRepository.Count> counts(@PathVariable long product) {
        return inventory.counts(product);
    }

    @PostMapping("/{product}/consume")
    public InventoryService.Movement consume(@PathVariable long product, @RequestBody Quantity body) {
        return inventory.consume(product, body.quantity());
    }

    @PostMapping("/{product}/write-off")
    public InventoryService.Movement writeOff(@PathVariable long product) {
        return inventory.writeOff(product);
    }

    @PostMapping("/{product}/counts")
    public Map<String, Long> recordCount(@PathVariable long product, @RequestBody CountRequest body) {
        return Map.of("id", inventory.count(product, body.batchId(), body.quantity()));
    }

    @PostMapping("/counts/{id}/apply")
    public void apply(@PathVariable long id) {
        inventory.applyCount(id);
    }
}
