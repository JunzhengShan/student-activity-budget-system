package edu.campus.budget.activity;
import java.time.LocalDateTime;
public record ActivityView(Long id, String name, Long typeId, LocalDateTime startTime,
        LocalDateTime endTime, String location, Integer expectedPeople, String description,
        String status, String organizationName, String typeName, Integer version) {}
