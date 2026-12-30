package dev.sablelife.client;

import dev.sablelife.heart.CoreRelations;
import java.math.BigDecimal;

final class RandomInterval {
    static String seconds(int ticks) {
        return BigDecimal.valueOf(ticks * 5L, 2).stripTrailingZeros().toPlainString();
    }

    static int range(String left, String right) {
        int a = ticks(left), b = ticks(right);
        return a == 0 || b == 0 ? 0 : CoreRelations.packRange(Math.min(a,b), Math.max(a,b));
    }

    static int ticks(String text) {
        try {
            int ticks = new BigDecimal(text).multiply(BigDecimal.valueOf(20)).intValueExact();
            return ticks >= 1 && ticks <= CoreRelations.MAX_RANDOM_TICKS ? ticks : 0;
        } catch (NumberFormatException | ArithmeticException invalid) {
            return 0;
        }
    }
}
