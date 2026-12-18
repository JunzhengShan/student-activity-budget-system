package edu.campus.budget.activity;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
public class ActivityForm {
    private String name, location, description;
    private Long typeId;
    private Integer expectedPeople, version;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) private LocalDateTime startTime, endTime;
    public String getName() { return name; }
    public void setName(String value) { name=value; }
    public String getLocation() { return location; }
    public void setLocation(String value) { location=value; }
    public String getDescription() { return description; }
    public void setDescription(String value) { description=value; }
    public Long getTypeId() { return typeId; }
    public void setTypeId(Long value) { typeId=value; }
    public Integer getExpectedPeople() { return expectedPeople; }
    public void setExpectedPeople(Integer value) { expectedPeople=value; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer value) { version=value; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime value) { startTime=value; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime value) { endTime=value; }
}
