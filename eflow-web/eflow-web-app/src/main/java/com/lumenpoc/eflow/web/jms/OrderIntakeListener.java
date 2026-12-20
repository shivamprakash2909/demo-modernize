package com.lumenpoc.eflow.web.jms;

import com.lumenpoc.eflow.web.dao.OrderDao;
import com.lumenpoc.eflow.web.handler.RecordOrderReceivedHandler;
import com.lumenpoc.eflow.web.model.OrderDocument;
import com.lumenpoc.eflow.web.model.OrderXmlCodec;
import com.lumenpoc.eflow.web.temporal.SimpleWorkflowClient;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.jms.Message;
import javax.jms.TextMessage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jms.annotation.JmsListener;

/**
 * Replaces legacy OrderIntakeMdb (S-D).
 * - Unparseable XML throws RuntimeException so Artemis redelivers (max 3) and routes poison messages to DLQ.
 * - Duplicates are rejected cleanly (logged and rejected, never creating duplicate workflows).
 * - Valid orders are persisted DB-first and trigger WF-01 + WF-02 in Temporal.
 */
public class OrderIntakeListener {
    private static final Logger LOG = LogManager.getLogger(OrderIntakeListener.class);

    private final RecordOrderReceivedHandler recordHandler;
    private final SimpleWorkflowClient workflowClient;
    private final OrderDao orderDao;

    public OrderIntakeListener(
            RecordOrderReceivedHandler recordHandler,
            SimpleWorkflowClient workflowClient,
            OrderDao orderDao) {
        this.recordHandler = recordHandler;
        this.workflowClient = workflowClient;
        this.orderDao = orderDao;
    }

    @JmsListener(destination = "${eflow.queues.webOrder:jms.WebOrderQueue}", containerFactory = "jmsListenerContainerFactory")
    public void onWebOrder(Message message) throws Exception {
        handleIncoming(message, "JMS_WEB_ORDER");
    }

    @JmsListener(destination = "${eflow.queues.order:jms.OrderQueue}", containerFactory = "jmsListenerContainerFactory")
    public void onOrder(Message message) throws Exception {
        handleIncoming(message, "JMS_ORDER");
    }

    public Map<String, Object> handleIncoming(Message message, String actor) throws Exception {
        if (!(message instanceof TextMessage)) {
            throw new IllegalArgumentException("Expected TextMessage");
        }
        String xml = ((TextMessage) message).getText();
        String scenario = message.getStringProperty("scenario");
        if (scenario == null || scenario.trim().isEmpty()) {
            scenario = "HAPPY";
        }
        return processXml(xml, "STANDARD", scenario, actor);
    }

    public Map<String, Object> processXml(String xml, String serviceType, String scenario, String actor) {
        // Throws IllegalArgumentException on malformed XML -> triggers Artemis redelivery -> DLQ
        OrderDocument doc = OrderXmlCodec.parseIncomingOrder(xml);
        return processOrder(doc, serviceType, scenario, actor);
    }

    public Map<String, Object> processOrder(OrderDocument doc, String serviceType, String scenario, String actor) {
        String orderId = doc.getOrderId();
        String wf01Id = "WF-01-" + orderId;
        String wf02Id = "WF-02-" + orderId;

        if (orderDao.exists(orderId) || workflowClient.isWorkflowRunning(wf01Id)) {
            LOG.warn("Rejecting duplicate order {} (already recorded or running)", orderId);
            Map<String, Object> dup = new LinkedHashMap<String, Object>();
            dup.put("orderId", orderId);
            dup.put("rejected", Boolean.TRUE);
            dup.put("reason", "DUPLICATE_ORDER");
            return dup;
        }

        Map<String, Object> recIn = new LinkedHashMap<String, Object>();
        recIn.put("orderDocument", doc);
        recIn.put("workflowId", wf01Id);
        recIn.put("serviceType", serviceType);
        recIn.put("actor", actor);
        recordHandler.execute(recIn);

        Map<String, Object> addrResult = workflowClient.runAddressValidation(wf01Id, doc, scenario);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("orderId", orderId);
        out.put("wf01WorkflowId", wf01Id);
        out.put("addressResult", addrResult);

        if ("COMPLETED".equals(addrResult.get("finalStatus")) && "VALID".equals(addrResult.get("outcome"))) {
            Map<String, Object> notifResult = workflowClient.runOrderNotification(wf02Id, doc, scenario);
            out.put("wf02WorkflowId", wf02Id);
            out.put("notificationResult", notifResult);
        } else if ("VALIDATION_UNAVAILABLE".equals(addrResult.get("outcome"))) {
            orderDao.updateStatus(orderId, "VALIDATION_UNAVAILABLE", "WF-01", true);
        }
        return out;
    }
}
