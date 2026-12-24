package edu.campus.budget.funds;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Base64;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

/** 以独立活动验证真实 MySQL 和 MyBatis 映射。每个用例结束回滚。 */
@SpringBootTest
@ActiveProfiles("funds-demo")
@Transactional
class FundsFlowIT {
    @Autowired JdbcTemplate sql;
    private void login(String username, String role) {
        var principal = UsernamePasswordAuthenticationToken.authenticated(username,null,
            java.util.List.of(new SimpleGrantedAuthority("ROLE_"+role)));
        SecurityContextHolder.getContext().setAuthentication(principal);
    }
    @AfterEach void logout() { SecurityContextHolder.clearContext(); }
    @Autowired ExpenseService expenses;
    @Autowired SettlementService settlements;
    @Autowired FundsService funds;
    long activity;
    long budget;

    @BeforeEach void seed() {
        assertEquals("student_activity_budget_integration",sql.queryForObject("SELECT DATABASE()",String.class));
        sql.update("""
            INSERT INTO activity(organization_id,owner_id,type_id,name,start_time,end_time,status)
            VALUES (1,1,1,'自动测试',NOW()-INTERVAL 2 DAY,NOW()-INTERVAL 1 DAY,'EXECUTING')
            """);
        activity=sql.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        sql.update("""
            INSERT INTO budget_application(activity_id,version_no,total_amount,status,submitted_by,submitted_at)
            VALUES (?,1,1200,'RETURNED',1,NOW()),(?,2,1000,'APPROVED',1,NOW())
            """,activity,activity);
        long returned = sql.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        budget=sql.queryForObject("SELECT id FROM budget_application WHERE activity_id=? AND status='APPROVED'",Long.class,activity);
        sql.update("""
            INSERT INTO budget_item(budget_application_id,category_id,purpose,quantity,unit_price,amount)
            VALUES (?,2,'初稿',1,1200,1200),(?,2,'物资',2,500,1000)
            """,returned,budget);
        sql.update("""
            INSERT INTO budget_review(budget_application_id,reviewer_id,result,opinion,reviewed_at)
            VALUES (?,2,'RETURNED','调整',NOW()),(?,2,'APPROVED','同意',NOW())
            """,returned,budget);
        login("demo_photo","OWNER");
    }

    private ExpenseService.Form form(String amount) {
        return new ExpenseService.Form(2L,amount,LocalDate.now().minusDays(1),"测试支出",0);
    }

    @Test void approvedByBudgetModuleThenSpentAndArchived() {
        sql.update("""
            INSERT INTO activity(organization_id,owner_id,type_id,name,start_time,end_time,location,expected_people)
            VALUES (1,1,1,'全流程',NOW()-INTERVAL 2 DAY,NOW()-INTERVAL 1 DAY,'展厅',50)
            """);
        long id=sql.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        long draft=budgets.createDraft("demo_photo",id);
        var item=new edu.campus.budget.budget.BudgetItemForm();
        item.setCategoryId(2L);
        item.setPurpose("展板");
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("100.00"));
        budgets.submitDraft("demo_photo",id,draft,"展览经费",item);
        budgetReviews.review("demo_reviewer",id,draft,"APPROVED","同意");
        var expense=expenses.create(id,form("850.00"));
        assertEquals("85.00",expense.execution().executionRate());
        expenses.cancel(expense.id(),new ExpenseService.Cancel("重复登记",0));
        var settlement=settlements.draft(id);
        assertEquals(draft,settlement.approvedBudgetId());
        var saved=settlements.save(settlement.id(),new SettlementService.Draft("实际无支出",null,settlement.version()));
        var pending=settlements.submit(saved.id(),new SettlementService.Submit(saved.version()));
        login("demo_reviewer","REVIEWER");
        settlements.review(pending.id(),new SettlementService.Review("APPROVED","通过",pending.version()));
        assertEquals("ARCHIVED",funds.activity(id).status());
        assertEquals(3,sql.queryForObject("""
            SELECT COUNT(*) FROM notification WHERE recipient_id=1 AND activity_id=?
             AND type IN ('BUDGET_REVIEWED','BUDGET_WARNING','SETTLEMENT_RESULT')
            """,Integer.class,id));
    }

    @Autowired edu.campus.budget.budget.BudgetService budgets;
    @Autowired edu.campus.budget.budget.BudgetReviewService budgetReviews;

    @Test void approvedVersionOnly() {
        assertEquals("1000.00",funds.report(null,activity,null,null,null).total().budget());
        var expense = expenses.create(activity,form("850.00"));
        assertEquals(budget,sql.queryForObject("SELECT approved_budget_id FROM expense WHERE id=?",Long.class,expense.id()));
        var draft = settlements.draft(activity);
        assertEquals(budget,draft.approvedBudgetId());
        assertEquals("850.00",draft.actualAmount());
        assertEquals("-150.00",draft.variance());
        expenses.edit(expense.id(),form("900.00"));
        var saved=settlements.save(draft.id(),new SettlementService.Draft("更新",null,draft.version()));
        assertEquals("-100.00",saved.variance());
    }

    @Test void pendingBudgetCannotSpend() {
        sql.update("UPDATE budget_application SET status='PENDING' WHERE id=?",budget);
        sql.update("UPDATE activity SET status='BUDGET_PENDING' WHERE id=?",activity);
        var error = assertThrows(ResponseStatusException.class,()->expenses.create(activity,form("10")));
        assertEquals(409,error.getStatusCode().value());
    }

    @Test void changedApprovalBlocksOldDraft() {
        var draft=settlements.draft(activity);
        sql.update("UPDATE budget_application SET status='RETURNED' WHERE id=?",budget);
        sql.update("""
            INSERT INTO budget_application(activity_id,version_no,total_amount,status,submitted_by,submitted_at)
            VALUES (?,3,1000,'APPROVED',1,NOW())
            """,activity);
        var error=assertThrows(ResponseStatusException.class,()->settlements.submit(draft.id(),
            new SettlementService.Submit(draft.version())));
        assertEquals(409,error.getStatusCode().value());
    }

    @Test void reviewerNeedsRoleAndScope() {
        login("demo_photo","OWNER");
        sql.update("INSERT INTO review_scope(reviewer_id,organization_id) VALUES(1,1)");
        assertNull(funds.mapper().activity(new FundsAccess.Actor(1L,true),activity));
        login("demo_music_reviewer","REVIEWER");
        var error = assertThrows(ResponseStatusException.class,()->expenses.list(activity));
        assertEquals(404,error.getStatusCode().value());
    }

    @Test void settlementFlow() throws Exception {
        var first = expenses.create(activity,form("850.00"));
        assertEquals("85.00",first.execution().executionRate());
        var extra = expenses.create(activity,form("200.00"));
        assertEquals("50.00",extra.execution().overrunAmount());
        var cancelled = expenses.cancel(extra.id(),new ExpenseService.Cancel("重复录入",0));
        assertEquals("150.00",cancelled.execution().remainingAmount());
        assertEquals(2,expenses.history(extra.id()).size());

        byte[] png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var file = new MockMultipartFile("file","票据.png","image/png",png);
        long old = expenses.upload(first.id(),file);
        var draft = settlements.draft(activity);
        var saved = settlements.save(draft.id(),new SettlementService.Draft("核对完毕",null,draft.version()));
        var submit = new SettlementService.Submit(saved.version());
        var pending = settlements.submit(draft.id(),submit);
        assertEquals(pending,settlements.submit(draft.id(),submit));
        login("demo_reviewer","REVIEWER");
        assertTrue(settlements.pending().contains(pending));
        settlements.review(pending.id(),new SettlementService.Review("RETURNED","请更正",pending.version()));

        login("demo_photo","OWNER");
        expenses.remove(first.id(),old);
        assertTrue(((java.util.List<?>)expenses.list(activity).get("files")).isEmpty());
        expenses.edit(first.id(),form("860.00"));
        expenses.upload(first.id(),file);
        var next = settlements.draft(activity);
        assertEquals(2,next.versionNo());
        assertEquals(1,sql.queryForObject("SELECT JSON_LENGTH(voucher_snapshot) FROM settlement_expense_snapshot WHERE settlement_application_id=?",Integer.class,draft.id()));
        var resubmitted = settlements.submit(next.id(),new SettlementService.Submit(next.version()));
        login("demo_reviewer","REVIEWER");
        settlements.review(next.id(),new SettlementService.Review("APPROVED",null,resubmitted.version()));
        assertEquals("ARCHIVED",funds.activity(activity).status());
        assertEquals("850.00",settlements.rounds(activity).get(1).actualAmount());
        assertArrayEquals(png,settlements.download(draft.id(),old).getBody().getContentAsByteArray());
        var report = funds.report(null,activity,null,null,null);
        assertEquals("-140.00",report.total().variance());
        assertEquals(new BigDecimal("860.00"),funds.mapper().spent(activity));
    }

    @Test void organizationBoundary() {
        login("demo_music","OWNER");
        var error = assertThrows(ResponseStatusException.class,()->expenses.list(activity));
        assertEquals(404,error.getStatusCode().value());
    }

    @Test void missingVoucher() {
        expenses.create(activity,form("1.00"));
        var draft = settlements.draft(activity);
        var saved = settlements.save(draft.id(),new SettlementService.Draft("说明",null,draft.version()));
        var error = assertThrows(ResponseStatusException.class,()->settlements.submit(saved.id(),
            new SettlementService.Submit(saved.version())));
        assertEquals(400,error.getStatusCode().value());
        assertTrue(error.getReason().contains("待补凭证"));
    }
}
