package com.lumenpoc.eflow.web.temporal;

import com.lumenpoc.eflow.web.model.OrderDocument;
import java.util.Map;

/**
 * Web-tier port for starting and querying Temporal workflows without coupling to worker implementation classes.
 */
public interface SimpleWorkflowClient {
    Map<String, Object> runAddressValidation(String workflowId, OrderDocument order, String scenario);
    Map<String, Object> runOrderNotification(String workflowId, OrderDocument order, String scenario);
    Map<String, Object> queryStatus(String workflowId);
    boolean isWorkflowRunning(String workflowId);
}
