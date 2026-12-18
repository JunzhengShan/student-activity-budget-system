package edu.campus.budget.web;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@ControllerAdvice
public class BusinessExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    public ModelAndView handle(ResponseStatusException ex) {
        ModelAndView view = new ModelAndView("business-error");
        view.setStatus(ex.getStatusCode());
        view.addObject("message", ex.getReason() == null ? "操作无法完成，请返回后重试。" : ex.getReason());
        return view;
    }
}
