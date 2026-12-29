package edu.campus.budget.funds;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record Execution(String approvedAmount, String actualAmount, String remainingAmount,
                        String overrunAmount, String executionRate, Level warningLevel,
                        String pendingAmount, String projectedRemaining, String projectedOverrun,
                        String projectedRate, Level projectedLevel) {
    enum Level { NORMAL, NEAR_LIMIT, LIMIT_REACHED, OVER_BUDGET }

    static Execution calculate(BigDecimal budget, BigDecimal spent) {
        return calculate(budget,spent,BigDecimal.ZERO);
    }

    public static Execution calculate(BigDecimal budget, BigDecimal spent, BigDecimal pending) {
        BigDecimal projected = spent.add(pending);
        return new Execution(money(budget), money(spent), difference(budget,spent), difference(spent,budget),
            rate(budget,spent), level(budget,spent), money(pending), difference(budget,projected),
            difference(projected,budget), rate(budget,projected), level(budget,projected));
    }

    private static Level level(BigDecimal budget, BigDecimal spent) {
        int compare = spent.compareTo(budget);
        if (compare>0) return Level.OVER_BUDGET;
        if (budget.signum()==0) return Level.NORMAL;
        if (compare==0) return Level.LIMIT_REACHED;
        return spent.compareTo(budget.multiply(new BigDecimal("0.8")))>=0 ? Level.NEAR_LIMIT : Level.NORMAL;
    }

    // 临界点增加显示精度，避免未达到阈值却显示 80% 或 100%。
    private static String rate(BigDecimal budget, BigDecimal spent) {
        if (budget.signum()==0) return null;
        BigDecimal percent = spent.movePointRight(2);
        for (int decimals=2; ; decimals++) {
            BigDecimal rounded = percent.divide(budget,decimals,RoundingMode.HALF_UP);
            if ((rounded.compareTo(BigDecimal.valueOf(80))!=0 && rounded.compareTo(BigDecimal.valueOf(100))!=0)
                || rounded.multiply(budget).compareTo(percent)==0) return rounded.toPlainString();
        }
    }

    private static String difference(BigDecimal a, BigDecimal b) {
        return money(a.subtract(b).max(BigDecimal.ZERO));
    }

    static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }
}
