package edu.campus.budget.activity;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.validation.Errors;

@Service
public class ActivityService {

    private final ActivityMapper mapper;

    public ActivityService(ActivityMapper mapper) {
        this.mapper = mapper;
    }

    public List<String> listNames(String username) {
        return mapper.findVisibleNames(username);
    }

    public List<ActivityView> list(String username, String keyword) {
        String filter = keyword == null ? null : keyword.trim();
        if (filter != null && filter.isEmpty()) filter = null;
        return mapper.findVisibleActivities(username, filter);
    }

    public ActivityView detail(String username, long id) {
        ActivityView activity = mapper.findVisible(username, id);
        if (activity == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "活动不存在或无权查看");
        return activity;
    }

    public boolean isOwner(String username) { return mapper.isActiveOwner(username) > 0; }
    public boolean canEdit(String username, long id) { return mapper.canEdit(username, id) > 0; }
    public List<ActivityType> types() { return mapper.findEnabledTypes(); }
    public void requireOwner(String username) {
        if (!isOwner(username)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅组织负责人可操作");
    }

    public void validate(ActivityForm f, Errors errors) {
        if (f.getName() == null || f.getName().isBlank() || f.getName().length() > 150)
            errors.rejectValue("name", "invalid", "活动名称必填，最多150字");
        if (f.getTypeId() == null || mapper.isEnabledType(f.getTypeId()) != 1)
            errors.rejectValue("typeId", "invalid", "请选择有效的活动类型");
        if (f.getStartTime() == null) errors.rejectValue("startTime", "invalid", "请填写开始时间");
        if (f.getEndTime() == null) errors.rejectValue("endTime", "invalid", "请填写结束时间");
        if (f.getStartTime() != null && f.getEndTime() != null && f.getEndTime().isBefore(f.getStartTime()))
            errors.rejectValue("endTime", "invalid", "结束时间不能早于开始时间");
        if (f.getLocation() == null || f.getLocation().isBlank() || f.getLocation().length() > 200)
            errors.rejectValue("location", "invalid", "地点必填，最多200字");
        if (f.getExpectedPeople() == null || f.getExpectedPeople() < 0)
            errors.rejectValue("expectedPeople", "invalid", "预计人数须为非负整数");
        if (f.getDescription() != null && f.getDescription().length() > 10000)
            errors.rejectValue("description", "invalid", "活动说明不能超过10000字");
    }

    public void create(String username, ActivityForm form) {
        if (mapper.create(username, form) != 1)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "组织、账号或类型状态已变化，请刷新重试");
    }
    public void update(String username, long id, ActivityForm form) {
        if (mapper.update(username, id, form) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "无权修改，或活动状态、版本已变化，请返回刷新");
    }
}
