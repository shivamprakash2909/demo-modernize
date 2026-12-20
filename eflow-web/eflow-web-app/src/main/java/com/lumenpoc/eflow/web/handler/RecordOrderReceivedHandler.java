package com.lumenpoc.eflow.web.handler;

import com.lumenpoc.eflow.web.dao.OrderDao;
import com.lumenpoc.eflow.web.model.OrderDocument;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handler for persisting incoming orders (replaces WLS OrderServiceBean + WLI RecordReceived).
 */
public class RecordOrderReceivedHandler implements StepHandler {
    private final OrderDao orderDao;

    public RecordOrderReceivedHandler(OrderDao orderDao) {
        this.orderDao = orderDao;
    }

    @Override
    @Transactional
    public Map<String, Object> execute(Map<String, Object> inputs) {
        OrderDocument doc = (OrderDocument) inputs.get("orderDocument");
        String workflowId = String.valueOf(inputs.get("workflowId"));
        String serviceType = String.valueOf(inputs.getOrDefault("serviceType", "FIBER_INTERNET"));
        String actor = String.valueOf(inputs.getOrDefault("actor", "ORDER_INTAKE"));

        if (orderDao.exists(doc.getOrderId())) {
            throw new DuplicateOrderException("Duplicate order: " + doc.getOrderId());
        }
        orderDao.insertOrderAndItems(doc, workflowId, serviceType, "RECEIVED", actor);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("orderId", doc.getOrderId());
        out.put("workflowId", workflowId);
        out.put("status", "RECEIVED");
        return out;
    }

    public static class DuplicateOrderException extends RuntimeException {
        public DuplicateOrderException(String message) {
            super(message);
        }
    }
}
