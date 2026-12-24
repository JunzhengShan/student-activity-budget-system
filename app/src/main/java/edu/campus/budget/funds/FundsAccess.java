package edu.campus.budget.funds;

/** 登录会话确定用户，数据库校验角色、组织和审核范围。 */
public interface FundsAccess {
    record Actor(long id, boolean reviewer) {}
    Actor current();
}
