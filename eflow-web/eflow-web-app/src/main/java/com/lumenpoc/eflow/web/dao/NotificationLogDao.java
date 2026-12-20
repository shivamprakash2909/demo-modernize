package com.lumenpoc.eflow.web.dao;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * DAO for notification_log (DB-first audit before broker publish).
 */
public class NotificationLogDao {
    private final JdbcTemplate jdbc;

    public NotificationLogDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long insertAttempt(String type, String businessId, String destination, String status, String payload, String errorMessage) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO notification_log (notification_type, business_id, destination, status, payload, error_message, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    new String[] { "notification_id" });
            ps.setString(1, type);
            ps.setString(2, businessId);
            ps.setString(3, destination);
            ps.setString(4, status);
            ps.setString(5, payload);
            ps.setString(6, errorMessage);
            ps.setTimestamp(7, Timestamp.from(Instant.now()));
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key != null ? key.longValue() : -1L;
    }

    public void updateStatus(long notificationId, String status, String errorMessage) {
        jdbc.update("UPDATE notification_log SET status = ?, error_message = ? WHERE notification_id = ?",
                status, errorMessage, notificationId);
    }

    public List<Map<String, Object>> findByBusinessId(String businessId) {
        return jdbc.queryForList(
                "SELECT notification_id, notification_type, business_id, destination, status, error_message, created_at "
                        + "FROM notification_log WHERE business_id = ? ORDER BY notification_id ASC",
                businessId);
    }
}
