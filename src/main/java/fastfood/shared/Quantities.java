package fastfood.shared;

import java.math.BigDecimal;

public final class Quantities {
    private static final BigDecimal MAX = new BigDecimal("999999999.999");

    private Quantities() {}

    public static void check(BigDecimal quantity, boolean allowZero) {
        if (quantity == null || quantity.signum() < 0 || (!allowZero && quantity.signum() == 0)) {
            throw Problem.invalid(allowZero ? "Введите неотрицательное количество." : "Введите количество больше нуля.");
        }
        if (quantity.compareTo(MAX) > 0 || quantity.stripTrailingZeros().scale() > 3) {
            throw Problem.invalid("Введите количество с точностью до трёх знаков после запятой.");
        }
    }

    public static void check(BigDecimal quantity, String unit, boolean allowZero) {
        check(quantity, allowZero);
        if (fractionalPieces(quantity, unit)) {
            throw Problem.invalid("Для продуктов в штуках введите целое количество.");
        }
    }

    public static boolean fractionalPieces(BigDecimal quantity, String unit) {
        return "шт.".equals(unit) && quantity.stripTrailingZeros().scale() > 0;
    }
}
