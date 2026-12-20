package com.lumenpoc.eflow.web.jms;

import com.lumenpoc.eflow.web.dao.NotificationLogDao;
import javax.jms.Message;
import javax.jms.TextMessage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jms.annotation.JmsListener;

/**
 * Consumes jms.NotificationQueue and records delivery in notification_log (Section 9).
 */
public class NotificationAuditListener {
    private static final Logger LOG = LogManager.getLogger(NotificationAuditListener.class);
    private final NotificationLogDao notificationLogDao;

    public NotificationAuditListener(NotificationLogDao notificationLogDao) {
        this.notificationLogDao = notificationLogDao;
    }

    @JmsListener(destination = "${eflow.queues.notification:jms.NotificationQueue}", containerFactory = "jmsListenerContainerFactory")
    public void onNotification(Message message) throws Exception {
        String body = (message instanceof TextMessage) ? ((TextMessage) message).getText() : String.valueOf(message);
        String businessId = message.getStringProperty("businessId");
        if (businessId == null || businessId.isEmpty()) {
            businessId = message.getJMSCorrelationID() != null ? message.getJMSCorrelationID() : "UNKNOWN";
        }
        LOG.info("Notification received on queue for businessId={}", businessId);
        notificationLogDao.insertAttempt("NOTIFICATION_CONSUMED", businessId, "jms.NotificationQueue", "RECEIVED", body, null);
    }
}
