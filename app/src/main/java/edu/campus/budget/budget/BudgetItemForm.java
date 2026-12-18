package edu.campus.budget.budget;

import java.math.BigDecimal;

public class BudgetItemForm {
    private Long categoryId;
    private String purpose;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long value) { categoryId = value; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String value) { purpose = value; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal value) { quantity = value; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal value) { unitPrice = value; }
}
