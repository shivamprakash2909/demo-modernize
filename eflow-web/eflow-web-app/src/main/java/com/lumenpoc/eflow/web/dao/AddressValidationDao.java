package com.lumenpoc.eflow.web.dao;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Idempotent upsert DAO for address_validation (PostgreSQL ON CONFLICT, matching legacy MERGE).
 */
public class AddressValidationDao {
    private final JdbcTemplate jdbc;

    public AddressValidationDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void upsert(String orderNumber, String workflowId, String outcome, String normalizedAddress) {
        int updated = jdbc.update(
                "UPDATE address_validation SET workflow_id = ?, outcome = ?, normalized_address = ?, checked_at = ? WHERE order_number = ?",
                workflowId, outcome, normalizedAddress, Timestamp.from(Instant.now()), orderNumber);
        if (updated == 0) {
            jdbc.update(
                    "INSERT INTO address_validation (order_number, workflow_id, outcome, normalized_address, checked_at) VALUES (?, ?, ?, ?, ?)",
                    orderNumber, workflowId, outcome, normalizedAddress, Timestamp.from(Instant.now()));
        }
    }

    public Map<String, Object> findByOrder(String orderNumber) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM address_validation WHERE order_number = ?", orderNumber);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
