package com.zjgsu.jby.notification.store;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
public class NotificationStore {
    private final JdbcTemplate db;
    private final ObjectMapper json = new ObjectMapper();
    private final RowMapper<Map<String, Object>> row = (rs, index) ->
            json.readValue(rs.getString("payload"), new TypeReference<Map<String, Object>>() {});

    public NotificationStore(JdbcTemplate db) {
        this.db = db;
    }

    public void add(Long userId, Map<String, Object> notification) {
        if (!(notification.get("eventId") instanceof String eventId) || eventId.isBlank()) {
            throw new IllegalArgumentException("通知缺少 eventId");
        }
        // 同一事件重复投递时保留第一次生成的通知，其他数据库错误交给监听器重试。
        db.update("""
                INSERT INTO t_notification (event_id, buyer_id, payload) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, eventId, userId, json.writeValueAsString(notification));
    }

    public List<Map<String, Object>> forUser(Long userId) {
        return db.query("SELECT payload FROM t_notification WHERE buyer_id = ? ORDER BY id DESC LIMIT 100",
                row, userId);
    }

    public List<Map<String, Object>> all() {
        return db.query("""
                SELECT payload FROM (
                    SELECT id, payload, ROW_NUMBER() OVER (PARTITION BY buyer_id ORDER BY id DESC) AS rn
                    FROM t_notification
                ) recent WHERE rn <= 100 ORDER BY id DESC
                """, row);
    }
}
