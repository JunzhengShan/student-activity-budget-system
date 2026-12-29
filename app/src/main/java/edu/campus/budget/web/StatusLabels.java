package edu.campus.budget.web;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;

@Component
public class StatusLabels {
    public String money(String value) {
        return String.format(java.util.Locale.US, "%,.2f", new BigDecimal(value));
    }
    public String quantity(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
    public String label(String value) {
        if (value == null) return "暂无";
        return switch (value) {
            case "BUDGET_PREPARATION" -> "预算准备中";
            case "BUDGET_PENDING" -> "预算待审核";
            case "EXECUTING" -> "经费执行中";
            case "SETTLEMENT_PENDING" -> "结算待审核";
            case "ARCHIVED" -> "已归档";
            case "DRAFT" -> "草稿";
            case "PENDING" -> "待审核";
            case "APPROVED" -> "已通过";
            case "RETURNED" -> "退回修改";
            case "REJECTED" -> "已驳回";
            default -> value;
        };
    }
}
