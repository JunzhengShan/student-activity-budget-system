package edu.campus.budget.activity;

import java.util.List;

import org.springframework.stereotype.Service;

@Service
public class ActivityService {

    private final ActivityMapper mapper;

    public ActivityService(ActivityMapper mapper) {
        this.mapper = mapper;
    }

    public List<String> listNames() {
        return mapper.findAllNames();
    }
}
