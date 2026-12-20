package com.lumenpoc.eflow.web.handler;

import com.lumenpoc.eflow.web.dao.NotificationLogDao;
import com.lumenpoc.eflow.web.dao.OrderDao;
import com.lumenpoc.eflow.web.jms.ArtemisPublisher;
import com.lumenpoc.eflow.web.model.NotificationDocument;
import com.lumenpoc.eflow.web.model.OrderDocument;
import com.lumenpoc.eflow.web.model.OrderXmlCodec;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Handler for WF-02 (publishNotification).
 * Follows Section 6.4: DB-first write to notification_log, publish second.
 * Because notification IS WF-02's purpose, publish failures are recorded and thrown so Temporal retries (up to 3)
 * and surfaces NOTIFICATION_NOT_SENT if exhausted.
 */
public class PublishOrderNotificationHandler implements StepHandler {
    private final NotificationLogDao notificationLogDao;
    private final OrderDao orderDao;
    private final ArtemisPublisher publisher;
    private final String notificationDestination;

    public PublishOrderNotificationHandler(
            NotificationLogDao notificationLogDao,
            OrderDao orderDao,
            ArtemisPublisher publisher,
            String notificationDestination) {
        this.notificationLogDao = notificationLogDao;
        this.orderDao = orderDao;
        this.publisher = publisher;
        this.notificationDestination = notificationDestination;
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> inputs) {
        String orderId = str(inputs.get("orderId"));
        String customerId = str(inputs.get("customerId"));
        int itemCount = parseInt(inputs.get("itemCount"), 0);
        String scenario = str(inputs.get("scenario"));
        String correlationId = str(inputs.get("correlationId"));

        String orderXml = str(inputs.get("orderXml"));
        if (!orderXml.isEmpty()) {
            OrderDocument order = OrderXmlCodec.orderFromXml(orderXml);
            if (orderId.isEmpty()) { orderId = order.getOrderId(); }
            if (customerId.isEmpty()) { customerId = order.getCustomerId(); }
            if (itemCount == 0) { itemCount = order.getItems().size(); }
        }

        NotificationDocument n = new NotificationDocument();
        n.setOrderId(orderId);
        n.setCustomerId(customerId);
        n.setSubject("Order Confirmation");
        n.setText("Order " + orderId + " received");
        n.setItemCount(itemCount);
        String xml = OrderXmlCodec.toXml(n);

        long logId = notificationLogDao.insertAttempt("ORDER_NOTIFICATION", orderId, notificationDestination, "PENDING", xml, null);

        if ("DOWNSTREAM_FAIL".equals(scenario)) {
            String err = "Simulated broker publish failure for scenario=DOWNSTREAM_FAIL";
            notificationLogDao.updateStatus(logId, "FAILED", err);
            if (orderDao.exists(orderId)) {
                orderDao.updateStatus(orderId, "NOTIFICATION_NOT_SENT", "WF-02", false);
            }
            throw new IllegalStateException(err);
        }

        try {
            Map<String, String> headers = new LinkedHashMap<String, String>();
            headers.put("type", "ORDER_NOTIFICATION");
            headers.put("businessId", orderId);
            headers.put("source", "WF-02");
            headers.put("scenario", scenario);
            publisher.send(notificationDestination, xml, headers, correlationId.isEmpty() ? orderId : correlationId);
            notificationLogDao.updateStatus(logId, "SENT", null);
            if (orderDao.exists(orderId)) {
                orderDao.updateStatus(orderId, "NOTIFIED", "WF-02", true);
            }
        } catch (Exception e) {
            notificationLogDao.updateStatus(logId, "FAILED", e.getMessage());
            throw new IllegalStateException("Failed to publish notification to " + notificationDestination, e);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("orderId", orderId);
        out.put("published", Boolean.TRUE);
        out.put("outcome", "NOTIFIED");
        out.put("notificationXml", xml);
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int parseInt(Object o, int def) {
        if (o == null) { return def; }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
