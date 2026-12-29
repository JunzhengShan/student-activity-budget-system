package edu.campus.budget.funds;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static edu.campus.budget.funds.Execution.Level.*;

class ExecutionTests {
    private Execution calculate(String budget,String spent) {
        return Execution.calculate(new BigDecimal(budget),new BigDecimal(spent));
    }

    @Test void warningUsesAmountsBeforeRounding() {
        Execution below = calculate("1000","799.99");
        assertEquals("79.999",below.executionRate());
        assertEquals("99.999",calculate("1000","999.99").executionRate());
        assertEquals("100.001",calculate("1000","1000.01").executionRate());
        assertEquals("100.00",calculate("1000","1000").executionRate());
        assertEquals(NORMAL,below.warningLevel());
        assertEquals(NEAR_LIMIT,calculate("1000","800").warningLevel());
        assertEquals(NEAR_LIMIT,calculate("1000","999.99").warningLevel());
        assertEquals(LIMIT_REACHED,calculate("1000","1000").warningLevel());
        assertEquals(OVER_BUDGET,calculate("1000","1000.01").warningLevel());
    }

    @Test void approvedBudgetAndOverspending() {
        var e = calculate("1000","850");
        assertEquals("150.00",e.remainingAmount());
        assertEquals("85.00",e.executionRate());
        assertEquals("0.00",e.overrunAmount());
        var over = calculate("1000","1050");
        assertEquals("50.00",over.overrunAmount());
        assertEquals("105.00",over.executionRate());
        assertEquals("0.00",over.remainingAmount());
    }

    @Test void zeroBudgetHasNoRate() {
        assertNull(calculate("0","0").executionRate());
        assertEquals(NORMAL,calculate("0","0").warningLevel());
        var e = calculate("0","10");
        assertNull(e.executionRate());
        assertEquals("10.00",e.overrunAmount());
        assertEquals(OVER_BUDGET,e.warningLevel());
    }
}
