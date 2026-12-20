package com.lumenpoc.eflow.web.dao;

import com.lumenpoc.eflow.web.model.LineItemDto;
import com.lumenpoc.eflow.web.model.OrderDocument;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * DAO for orders, order_history, and order_line_items using exact NUMERIC/BigDecimal amounts.
 */
public class OrderDao {
    private final JdbcTemplate jdbc;

    public OrderDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean exists(String orderNumber) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE order_number = ?", Integer.class, orderNumber);
        return count != null && count > 0;
    }

    public void insertOrderAndItems(OrderDocument doc, String workflowId, String serviceType, String status, String actor) {
        jdbc.update(
                "INSERT INTO orders (order_number, workflow_id, customer_account, service_type, status, amount, ship_street, ship_city, ship_postcode, submitted_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                doc.getOrderId(),
                workflowId,
                doc.getCustomerId(),
                serviceType,
                status,
                doc.getAmount(),
                doc.getShipTo().getStreet(),
                doc.getShipTo().getCity(),
                doc.getShipTo().getPostcode(),
                Timestamp.from(Instant.now()));

        for (LineItemDto item : doc.getItems()) {
            jdbc.update(
                    "INSERT INTO order_line_items (order_number, sku, quantity) VALUES (?, ?, ?)",
                    doc.getOrderId(), item.getSku(), item.getQuantity());
        }
        appendHistory(doc.getOrderId(), null, status, actor);
    }

    public void updateStatus(String orderNumber, String newStatus, String actor, boolean terminal) {
        String current = jdbc.queryForObject("SELECT status FROM orders WHERE order_number = ?", String.class, orderNumber);
        if (terminal) {
            jdbc.update("UPDATE orders SET status = ?, resolved_at = ? WHERE order_number = ?",
                    newStatus, Timestamp.from(Instant.now()), orderNumber);
        } else {
            jdbc.update("UPDATE orders SET status = ? WHERE order_number = ?", newStatus, orderNumber);
        }
        appendHistory(orderNumber, current, newStatus, actor);
    }

    public void appendHistory(String orderNumber, String fromStatus, String toStatus, String actor) {
        jdbc.update(
                "INSERT INTO order_history (order_number, from_status, to_status, changed_at, actor) VALUES (?, ?, ?, ?, ?)",
                orderNumber, fromStatus, toStatus, Timestamp.from(Instant.now()), actor);
    }

    public Map<String, Object> findOrder(String orderNumber) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM orders WHERE order_number = ?", orderNumber);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> findHistory(String orderNumber) {
        return jdbc.queryForList("SELECT from_status, to_status, changed_at, actor FROM order_history WHERE order_number = ? ORDER BY history_id ASC",
                orderNumber);
    }
}
