package fastfood.purchasing.domain;

import fastfood.shared.Problem;

public final class SupplyOrder {
    public enum Status { DRAFT, SENT, CONFIRMED, REJECTED }

    private final long id;
    private final long supplierId;
    private Status status;

    public SupplyOrder(long id, long supplierId, Status status) {
        this.id = id;
        this.supplierId = supplierId;
        this.status = status;
    }

    public long id() { return id; }
    public long supplierId() { return supplierId; }
    public Status status() { return status; }

    public void requireDraft() {
        if (status != Status.DRAFT) {
            throw Problem.conflict("Состав закупки можно менять только в черновике.");
        }
    }

    public void send(boolean hasLines) {
        requireDraft();
        if (!hasLines) {
            throw Problem.conflict("Добавьте продукты перед отправкой поставщику.");
        }
        status = Status.SENT;
    }

    public void requireWaitingForReply() {
        if (status != Status.SENT) {
            throw Problem.conflict("Ответ поставщика можно записать для отправленной закупки.");
        }
    }

    public void respond(boolean accepted) {
        requireWaitingForReply();
        status = accepted ? Status.CONFIRMED : Status.REJECTED;
    }

    public void requireConfirmed() {
        if (status != Status.CONFIRMED) {
            throw Problem.conflict("Для отгрузки нужно подтверждение поставщика.");
        }
    }
}
