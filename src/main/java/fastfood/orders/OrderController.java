package fastfood.orders;

import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    public record Quantity(BigDecimal quantity) {}

    private final OrderCommands commands;
    private final OrderQueries queries;

    public OrderController(OrderCommands commands, OrderQueries queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping
    public List<OrderStore.OrderSummary> list() {
        return queries.list();
    }

    @GetMapping("/menu")
    public List<CustomerOrder.MenuItem> menu() {
        return queries.menu();
    }

    @GetMapping("/{id}")
    public OrderQueries.OrderView details(@PathVariable long id) {
        return queries.details(id);
    }

    @PostMapping
    public OrderQueries.OrderView create() {
        return queries.details(commands.create());
    }

    @PutMapping("/{id}/lines/{item}")
    public OrderQueries.OrderView putLine(@PathVariable long id, @PathVariable long item, @RequestBody Quantity body) {
        int quantity;
        try {
            quantity = body.quantity() == null ? 0 : body.quantity().intValueExact();
        } catch (ArithmeticException error) {
            throw Problem.invalid("Введите целое количество от 1 до 999.");
        }
        commands.putLine(id, item, quantity);
        return queries.details(id);
    }

    @DeleteMapping("/{id}/lines/{item}")
    public OrderQueries.OrderView removeLine(@PathVariable long id, @PathVariable long item) {
        commands.removeLine(id, item);
        return queries.details(id);
    }

    @PostMapping("/{id}/lines/{item}/prepare")
    public OrderQueries.OrderView prepare(@PathVariable long id, @PathVariable long item) {
        commands.prepare(id, item);
        return queries.details(id);
    }

    @PostMapping("/{id}/{action}")
    public OrderQueries.OrderView change(@PathVariable long id, @PathVariable String action) {
        switch (action) {
            case "place" -> commands.place(id);
            case "start" -> commands.start(id);
            case "issue" -> commands.issue(id);
            case "cancel" -> commands.cancel(id);
            default -> throw Problem.missing("Операция с заказом не найдена.");
        }
        return queries.details(id);
    }
}
