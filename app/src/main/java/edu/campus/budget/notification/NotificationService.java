package edu.campus.budget.notification;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationService {
    private final JdbcTemplate jdbc;
    public NotificationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Map<String,Object>> list(String username) {
        return jdbc.queryForList("""
            SELECT n.id,n.activity_id,n.type,n.content,n.is_read,n.created_at
            FROM notification n JOIN sys_user u ON u.id=n.recipient_id
            WHERE u.username=? AND u.enabled=TRUE ORDER BY n.created_at DESC,n.id DESC
            """, username);
    }
    public int unreadCount(String username) {
        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*) FROM notification n JOIN sys_user u ON u.id=n.recipient_id
            WHERE u.username=? AND u.enabled=TRUE AND n.is_read=FALSE
            """, Integer.class, username);
        return count == null ? 0 : count;
    }
    public void markRead(String username, long id) {
        int changed = jdbc.update("""
            UPDATE notification SET is_read=TRUE
            WHERE id=? AND recipient_id=(SELECT id FROM sys_user WHERE username=? AND enabled=TRUE)
            """, id, username);
        if (changed == 0) {
            Integer owned = jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification n JOIN sys_user u ON u.id=n.recipient_id
                WHERE n.id=? AND u.username=? AND u.enabled=TRUE AND n.is_read=TRUE
                """, Integer.class, id, username);
            if (owned == null || owned == 0)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "消息不存在或无权访问");
        }
    }
}
