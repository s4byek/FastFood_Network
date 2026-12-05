package fastfood.orders;

import fastfood.shared.Problem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class CustomerOrder {
    public enum Status { DRAFT, PLACED, COOKING, READY, COMPLETED, CANCELLED }

    public record MenuItem(long id, String title, BigDecimal price) {}

    public record Line(long menuItemId, String title, BigDecimal price, int quantity, boolean prepared) {
        public BigDecimal subtotal() {
            return price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    private final long id;
    private final Instant createdAt;
    private final List<Line> lines;
    private Status status;
    private Instant issuedAt;

    public CustomerOrder(long id, Status status, Instant createdAt, Instant issuedAt, List<Line> lines) {
        this.id = id;
        this.status = status;
        this.createdAt = createdAt;
        this.issuedAt = issuedAt;
        this.lines = new ArrayList<>(lines);
    }

    public long id() { return id; }
    public Status status() { return status; }
    public Instant createdAt() { return createdAt; }
    public Instant issuedAt() { return issuedAt; }
    public List<Line> lines() { return List.copyOf(lines); }

    public BigDecimal total() {
        return lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void putLine(MenuItem item, int quantity) {
        requireDraft();
        if (quantity < 1 || quantity > 999) {
            throw Problem.invalid("Введите количество от 1 до 999.");
        }
        Line line = new Line(item.id(), item.title(), item.price(), quantity, false);
        int index = indexOf(item.id());
        if (index >= 0) {
            lines.set(index, line);
        } else {
            lines.add(line);
        }
    }

    public void removeLine(long menuItemId) {
        requireDraft();
        lines.removeIf(line -> line.menuItemId() == menuItemId);
    }

    public void place(List<MenuItem> menu) {
        requireDraft();
        if (lines.isEmpty()) {
            throw Problem.conflict("Добавьте хотя бы одну позицию перед передачей на кухню.");
        }
        List<Line> snapshot = new ArrayList<>();
        for (Line line : lines) {
            MenuItem item = menu.stream().filter(entry -> entry.id() == line.menuItemId()).findFirst()
                    .orElseThrow(() -> Problem.conflict("Позиция «" + line.title() + "» недоступна."));
            snapshot.add(new Line(item.id(), item.title(), item.price(), line.quantity(), false));
        }
        lines.clear();
        lines.addAll(snapshot);
        status = Status.PLACED;
    }

    public void startCooking() {
        require(Status.PLACED, "Начать приготовление можно после передачи заказа на кухню.");
        status = Status.COOKING;
    }

    public boolean prepareLine(long menuItemId) {
        int index = indexOf(menuItemId);
        if (index < 0) {
            throw Problem.missing("В этом заказе нет такой позиции.");
        }
        Line line = lines.get(index);
        if (line.prepared() && (status == Status.COOKING || status == Status.READY)) {
            return false;
        }
        require(Status.COOKING, "Сначала начните приготовление заказа.");
        lines.set(index, new Line(line.menuItemId(), line.title(), line.price(), line.quantity(), true));
        if (lines.stream().allMatch(Line::prepared)) {
            status = Status.READY;
        }
        return true;
    }

    public boolean issue(Instant now) {
        if (status == Status.COMPLETED) {
            return false;
        }
        require(Status.READY, "Выдать можно только полностью готовый заказ.");
        status = Status.COMPLETED;
        issuedAt = now;
        return true;
    }

    public boolean cancel() {
        if (status == Status.CANCELLED) {
            return false;
        }
        if (status != Status.DRAFT && status != Status.PLACED) {
            throw Problem.conflict("Отменить заказ можно только до начала приготовления.");
        }
        status = Status.CANCELLED;
        return true;
    }

    private int indexOf(long menuItemId) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).menuItemId() == menuItemId) {
                return i;
            }
        }
        return -1;
    }

    private void requireDraft() {
        require(Status.DRAFT, "Позиции можно менять только в черновике.");
    }

    private void require(Status expected, String message) {
        if (status != expected) {
            throw Problem.conflict(message);
        }
    }
}
