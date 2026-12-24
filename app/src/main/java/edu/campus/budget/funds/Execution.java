package edu.campus.budget.funds;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record Execution(String approvedAmount, String actualAmount, String remainingAmount,
                        String overrunAmount, String executionRate, Level warningLevel) {
    enum Level { NORMAL, NEAR_LIMIT, LIMIT_REACHED, OVER_BUDGET }

    static Execution calculate(BigDecimal budget, BigDecimal spent) {
        int compare = spent.compareTo(budget);
        Level level = Level.NORMAL;
        if (compare > 0) level = Level.OVER_BUDGET;
        else if (budget.signum() > 0) {
            if (compare == 0) level = Level.LIMIT_REACHED;
            else if (spent.compareTo(budget.multiply(new BigDecimal("0.8"))) >= 0) level = Level.NEAR_LIMIT;
        }
        String rate = budget.signum() == 0 ? null :
            spent.movePointRight(2).divide(budget, 2, RoundingMode.HALF_UP).toPlainString();
        return new Execution(money(budget), money(spent), money(budget.subtract(spent).max(BigDecimal.ZERO)),
            money(spent.subtract(budget).max(BigDecimal.ZERO)), rate, level);
    }

    static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }
}
