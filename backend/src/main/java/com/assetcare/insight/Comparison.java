package com.assetcare.insight;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The arithmetic behind repair-or-replace. */
final class Comparison {
    private Comparison() {}

    /** An up-front cost spread over the years it buys, plus yearly upkeep. */
    static BigDecimal yearly(BigDecimal upFront, BigDecimal years, BigDecimal upkeep) {
        return upFront.divide(years, 2, RoundingMode.HALF_UP).add(upkeep);
    }

    static BigDecimal ratio(BigDecimal part, BigDecimal whole) {
        return whole == null || whole.signum() == 0 ? null : part.divide(whole, 2, RoundingMode.HALF_UP);
    }
}
