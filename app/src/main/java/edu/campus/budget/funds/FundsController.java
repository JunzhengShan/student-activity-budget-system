package edu.campus.budget.funds;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@Controller
@EnableScheduling
class FundsPage {
    private final FundsService funds;
    FundsPage(FundsService funds) { this.funds=funds; }

    @GetMapping("/funds")
    String page(@RequestParam(required=false) Long activityId) {
        funds.actor();
        if (activityId != null) funds.activity(activityId);
        return "funds";
    }

    @Scheduled(initialDelay=30000, fixedDelay=3600000)
    void remind() { funds.mapper().remind(); }
}

@RestController
@RequestMapping("/api")
class FundsController {
    private final FundsService funds;
    private final ExpenseService expenses;
    private final SettlementService settlements;

    FundsController(FundsService funds, ExpenseService expenses, SettlementService settlements) {
        this.funds=funds;
        this.expenses=expenses;
        this.settlements=settlements;
    }

    record Result(int code,String message,Object data) {}
    private Result ok(Object data) { return new Result(0,"成功",data); }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Result> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(new Result(ex.getStatusCode().value(),ex.getReason(),null));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingServletRequestPartException.class})
    ResponseEntity<Result> invalid() {
        return ResponseEntity.badRequest().body(new Result(400,"请检查日期、编号和必填字段",null));
    }

    @ExceptionHandler(IOException.class)
    ResponseEntity<Result> storage() {
        return ResponseEntity.internalServerError().body(new Result(500,"凭证保存失败，请检查存储目录后重试",null));
    }

    @GetMapping("/funds/workspace")
    Result workspace() { return ok(funds.workspace()); }

    @GetMapping("/activities/{id}/budget-execution")
    Result execution(@PathVariable long id) { return ok(funds.execution(funds.activity(id))); }

    @GetMapping("/activities/{id}/expenses")
    Result list(@PathVariable long id) { return ok(expenses.list(id)); }

    @PostMapping("/activities/{id}/expenses")
    Result create(@PathVariable long id,@RequestBody ExpenseService.Form form) { return ok(expenses.create(id,form)); }

    @PatchMapping("/expenses/{id}")
    Result edit(@PathVariable long id,@RequestBody ExpenseService.Form form) { return ok(expenses.edit(id,form)); }

    @PostMapping("/expenses/{id}/void")
    Result cancel(@PathVariable long id,@RequestBody ExpenseService.Cancel form) { return ok(expenses.cancel(id,form)); }

    @GetMapping("/reviews/expenses/queue")
    Result reviewQueue() { return ok(expenses.queue()); }

    @GetMapping("/reviews/expenses")
    Result pendingExpenses() { return ok(expenses.pendingActivities()); }

    @PostMapping("/expenses/{id}/submit")
    Result submitExpense(@PathVariable long id,@RequestBody ExpenseService.Submit form) {
        return ok(expenses.submit(id,form));
    }

    @PostMapping("/expenses/{id}/review")
    Result reviewExpense(@PathVariable long id,@RequestBody ExpenseService.Review form) {
        return ok(expenses.review(id,form));
    }

    @PostMapping("/expenses/{id}/reopen")
    Result reopen(@PathVariable long id,@RequestBody ExpenseService.Cancel form) {
        return ok(expenses.reopen(id,form));
    }

    @GetMapping("/expenses/{id}/submissions")
    Result submissions(@PathVariable long id) { return ok(expenses.submissions(id)); }

    @GetMapping("/expenses/{id}/submissions/{round}/attachments/{file}")
    ResponseEntity<FileSystemResource> priorVoucher(@PathVariable long id,@PathVariable int round,@PathVariable long file) {
        return expenses.historical(id,round,file);
    }

    @GetMapping("/expenses/{id}/history")
    Result history(@PathVariable long id) { return ok(expenses.history(id)); }

    @PostMapping(value="/expenses/{id}/attachments",headers="X-Funds-Request=1")
    Result upload(@PathVariable long id,@RequestPart("file") MultipartFile file) throws IOException {
        return ok(Map.of("id",expenses.upload(id,file)));
    }

    @DeleteMapping("/expenses/{id}/attachments/{file}")
    Result remove(@PathVariable long id,@PathVariable long file) {
        expenses.remove(id,file);
        return ok(null);
    }

    @GetMapping("/expenses/{id}/attachments/{file}")
    ResponseEntity<FileSystemResource> download(@PathVariable long id,@PathVariable long file) {
        return expenses.download(id,file);
    }

    @GetMapping("/activities/{id}/settlements")
    Result rounds(@PathVariable long id) { return ok(settlements.rounds(id)); }

    @GetMapping("/settlements/{id}")
    Result detail(@PathVariable long id) { return ok(settlements.detail(id)); }

    @PostMapping(value="/activities/{id}/settlements/draft",headers="X-Funds-Request=1")
    Result draft(@PathVariable long id) { return ok(settlements.draft(id)); }

    @PutMapping("/settlements/{id}/draft")
    Result save(@PathVariable long id,@RequestBody SettlementService.Draft form) { return ok(settlements.save(id,form)); }

    @PostMapping("/settlements/{id}/submit")
    Result submit(@PathVariable long id,@RequestBody SettlementService.Submit form) { return ok(settlements.submit(id,form)); }

    @GetMapping("/reviews/settlements")
    Result pending() { return ok(settlements.pending()); }

    @PostMapping("/settlements/{id}/review")
    Result review(@PathVariable long id,@RequestBody SettlementService.Review form) { return ok(settlements.review(id,form)); }

    @GetMapping("/settlements/{id}/attachments/{file}")
    ResponseEntity<FileSystemResource> snapshot(@PathVariable long id,@PathVariable long file) {
        return settlements.download(id,file);
    }

    @GetMapping("/reports/funds")
    Result report(@RequestParam(required=false) Long organizationId,@RequestParam(required=false) Long activityId,
                  @RequestParam(required=false) Long categoryId,@RequestParam(required=false) LocalDate from,
                  @RequestParam(required=false) LocalDate to) {
        return ok(funds.report(organizationId,activityId,categoryId,from,to));
    }

    @GetMapping("/activities/{id}/budget-reference")
    Result reference(@PathVariable long id) { return ok(funds.references(id)); }
}
