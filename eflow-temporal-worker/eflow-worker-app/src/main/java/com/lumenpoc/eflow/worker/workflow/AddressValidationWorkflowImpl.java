package com.lumenpoc.eflow.worker.workflow;

import com.lumenpoc.eflow.worker.activity.AddressValidationActivities;
import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import io.temporal.workflow.Workflow;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WF-01 AddressValidation Temporal workflow.
 * Deterministic orchestration only: validateAddress has 0 retries (preserving legacy WF-01),
 * saveValidation is idempotent with bounded retries.
 */
public class AddressValidationWorkflowImpl implements AddressValidationWorkflow {
    private String currentStep = "START";
    private String finalStatus = "RUNNING";
    private String outcome = "";
    private String orderId = "";

    private final AddressValidationActivities validateActivities = Workflow.newActivityStub(
            AddressValidationActivities.class,
            ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofSeconds(5))
                    .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(1).build())
                    .build());

    private final AddressValidationActivities saveActivities = Workflow.newActivityStub(
            AddressValidationActivities.class,
            ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofSeconds(5))
                    .setRetryOptions(RetryOptions.newBuilder()
                            .setMaximumAttempts(3)
                            .setInitialInterval(Duration.ofMillis(200))
                            .build())
                    .build());

    @Override
    public Map<String, Object> execute(Map<String, Object> input) {
        this.orderId = String.valueOf(input.get("orderId"));
        String workflowId = Workflow.getInfo().getWorkflowId();

        this.currentStep = "ValidateAddressSOAP";
        Map<String, Object> valResult;
        try {
            valResult = validateActivities.validateAddress(input);
        } catch (Exception e) {
            this.currentStep = "SoapFailure";
            this.finalStatus = "FAILED";
            this.outcome = "VALIDATION_UNAVAILABLE";
            return result(workflowId);
        }

        if (!Boolean.TRUE.equals(valResult.get("available"))) {
            this.currentStep = "SoapFailure";
            this.finalStatus = "FAILED";
            this.outcome = "VALIDATION_UNAVAILABLE";
            return result(workflowId);
        }

        String status = String.valueOf(valResult.get("status"));
        String normalized = String.valueOf(valResult.get("normalized"));

        this.currentStep = "VALID".equals(status) ? "SaveValid" : "SaveInvalid";
        Map<String, Object> saveIn = new LinkedHashMap<String, Object>();
        saveIn.put("orderId", orderId);
        saveIn.put("workflowId", workflowId);
        saveIn.put("status", status);
        saveIn.put("normalized", normalized);
        Map<String, Object> saveResult = saveActivities.saveValidation(saveIn);

        this.currentStep = "VALID".equals(status) ? "EndValid" : "EndInvalid";
        this.finalStatus = "COMPLETED";
        this.outcome = String.valueOf(saveResult.get("outcome"));

        Map<String, Object> out = result(workflowId);
        out.put("normalized", normalized);
        out.put("replyXml", saveResult.get("replyXml"));
        return out;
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
