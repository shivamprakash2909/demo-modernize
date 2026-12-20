package com.lumenpoc.eflow.worker.workflow;

import com.lumenpoc.eflow.worker.activity.OrderNotificationActivities;
import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import io.temporal.failure.ActivityFailure;
import io.temporal.workflow.Workflow;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WF-02 OrderNotification Temporal workflow.
 * Bounded retry (max 3 attempts with backoff); surfaces exhausted failures as FAILED/NOTIFICATION_NOT_SENT.
 */
public class OrderNotificationWorkflowImpl implements OrderNotificationWorkflow {
    private String currentStep = "START";
    private String finalStatus = "RUNNING";
    private String outcome = "";
    private String orderId = "";

    private final OrderNotificationActivities activities = Workflow.newActivityStub(
            OrderNotificationActivities.class,
            ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofSeconds(10))
                    .setRetryOptions(RetryOptions.newBuilder()
                            .setMaximumAttempts(3)
                            .setInitialInterval(Duration.ofMillis(200))
                            .setBackoffCoefficient(2.0)
                            .build())
                    .build());

    @Override
    public Map<String, Object> execute(Map<String, Object> input) {
        this.orderId = String.valueOf(input.get("orderId"));
        String workflowId = Workflow.getInfo().getWorkflowId();
        Map<String, Object> req = new LinkedHashMap<String, Object>(input);
        req.put("correlationId", "CORR-" + workflowId);

        this.currentStep = "PublishNotification";
        try {
            Map<String, Object> res = activities.publishNotification(req);
            this.currentStep = "EndNotified";
            this.finalStatus = "COMPLETED";
            this.outcome = String.valueOf(res.get("outcome"));
            Map<String, Object> out = result(workflowId);
            out.put("notificationXml", res.get("notificationXml"));
            return out;
        } catch (ActivityFailure e) {
            this.currentStep = "EndNotSent";
            this.finalStatus = "FAILED";
            this.outcome = "NOTIFICATION_NOT_SENT";
            return result(workflowId);
        }
    }

    @Override
    public Map<String, Object> getStatus() {
        return result(Workflow.getInfo().getWorkflowId());
    }

    private Map<String, Object> result(String workflowId) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("workflowId", workflowId);
        m.put("orderId", orderId);
        m.put("currentStep", currentStep);
        m.put("finalStatus", finalStatus);
        m.put("outcome", outcome);
        return m;
    }
}
