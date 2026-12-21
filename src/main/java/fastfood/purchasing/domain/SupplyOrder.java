package fastfood.purchasing.domain;

import fastfood.shared.Problem;

public final class SupplyOrder {
    public enum Status { DRAFT, SEND_FAILED, SENT, CONFIRMED, REJECTED }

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

    public String sendKey() {
        return "purchase-" + id;
    }

    public boolean needsSending(boolean hasLines) {
        if (status != Status.DRAFT && status != Status.SEND_FAILED) {
            return false;
        }
        if (!hasLines) {
            throw Problem.conflict("Добавьте продукты перед отправкой поставщику.");
        }
        return true;
    }

    public void recordSending(boolean success) {
        if (status != Status.DRAFT && status != Status.SEND_FAILED) {
            throw Problem.conflict("Заказ уже отправлен.");
        }
        status = success ? Status.SENT : Status.SEND_FAILED;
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
