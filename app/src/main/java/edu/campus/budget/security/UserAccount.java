package edu.campus.budget.security;

public record UserAccount(Long id, String username, String passwordHash, boolean enabled) {}
