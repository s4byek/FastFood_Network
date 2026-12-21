package fastfood.purchasing.domain;

import fastfood.shared.Problem;

public final class Delivery {
    public enum Status {
        EXPECTED, CANCELLED, DISPATCHED, ARRIVED, CHECKED_OK, CHECKED_FAILED, REJECTED, ACCEPTED, RETURN_PENDING, RETURNED
    }

    private Status status;

    private String rejectionReason;

    public Delivery(Status status, String rejectionReason) {
        this.status = status;
        this.rejectionReason = rejectionReason;
    }

    public String rejectionReason() {
        return rejectionReason;
    }

    public Status status() {
        return status;
    }

    public void cancelExpectation() {
        require(Status.EXPECTED, "Ожидание можно отменить только до отгрузки.");
        status = Status.CANCELLED;
    }

    public void dispatch() {
        require(Status.EXPECTED, "Отгрузку можно зарегистрировать для ожидаемой поставки.");
        status = Status.DISPATCHED;
    }

    public void arrive() {
        require(Status.DISPATCHED, "Сначала зарегистрируйте отгрузку.");
        status = Status.ARRIVED;
    }

    public void inspect(boolean suitable) {
        if (status != Status.ARRIVED && status != Status.CHECKED_OK && status != Status.CHECKED_FAILED) {
            throw Problem.conflict("Проверить можно прибывшую поставку до принятия или отклонения.");
        }
        status = suitable ? Status.CHECKED_OK : Status.CHECKED_FAILED;
    }

    public boolean accept() {
        if (status == Status.ACCEPTED) {
            return false;
        }
        require(Status.CHECKED_OK, "Для приёмки нужна положительная проверка всей поставки.");
        status = Status.ACCEPTED;
        return true;
    }

    public void reject(String reason) {
        require(Status.CHECKED_FAILED, "Для отклонения нужна отрицательная проверка поставки.");
        if (reason == null || reason.isBlank()) {
            throw Problem.invalid("Укажите причину отклонения поставки.");
        }
        if (reason.strip().length() > 300) {
            throw Problem.invalid("Сократите причину отклонения до 300 символов.");
        }
        rejectionReason = reason.strip();
        status = Status.REJECTED;
    }

    public void requestReturn() {
        require(Status.REJECTED, "Сначала отклоните поставку.");
        status = Status.RETURN_PENDING;
    }

    public void confirmReturn() {
        require(Status.RETURN_PENDING, "Сначала оформите возврат.");
        status = Status.RETURNED;
    }

    private void require(Status expected, String message) {
        if (status != expected) {
            throw Problem.conflict(message);
        }
    }
}
