package com.lumenpoc.eflow.web.temporal;

import com.lumenpoc.eflow.web.model.OrderDocument;
import com.lumenpoc.eflow.web.model.OrderXmlCodec;
import io.temporal.api.enums.v1.WorkflowExecutionStatus;
import io.temporal.api.enums.v1.WorkflowIdReusePolicy;
import io.temporal.api.workflowservice.v1.DescribeWorkflowExecutionRequest;
import io.temporal.api.workflowservice.v1.DescribeWorkflowExecutionResponse;
import io.temporal.api.common.v1.WorkflowExecution;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowClientOptions;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowStub;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Untyped Temporal WorkflowClient wrapper starting WF-01 and WF-02 on separate task queues.
 */
public class TemporalSimpleWorkflowClient implements SimpleWorkflowClient {
    private final WorkflowServiceStubs serviceStubs;
    private final WorkflowClient client;
    private final String namespace;
    private final String addressTaskQueue;
    private final String notificationTaskQueue;

    public TemporalSimpleWorkflowClient(
            String temporalAddress,
            String namespace,
            String addressTaskQueue,
            String notificationTaskQueue) {
        this.namespace = namespace;
        this.addressTaskQueue = addressTaskQueue;
        this.notificationTaskQueue = notificationTaskQueue;
        this.serviceStubs = WorkflowServiceStubs.newServiceStubs(
                WorkflowServiceStubsOptions.newBuilder().setTarget(temporalAddress).build());
        this.client = WorkflowClient.newInstance(serviceStubs,
                WorkflowClientOptions.newBuilder().setNamespace(namespace).build());
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> runAddressValidation(String workflowId, OrderDocument order, String scenario) {
        WorkflowStub stub = client.newUntypedWorkflowStub(
                "AddressValidationWorkflow",
                WorkflowOptions.newBuilder()
                        .setWorkflowId(workflowId)
                        .setTaskQueue(addressTaskQueue)
                        .setWorkflowExecutionTimeout(Duration.ofMinutes(2))
                        .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE)
                        .build());
        Map<String, Object> input = toInputMap(workflowId, order, scenario);
        stub.start(input);
        return stub.getResult(Map.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> runOrderNotification(String workflowId, OrderDocument order, String scenario) {
        WorkflowStub stub = client.newUntypedWorkflowStub(
                "OrderNotificationWorkflow",
                WorkflowOptions.newBuilder()
                        .setWorkflowId(workflowId)
                        .setTaskQueue(notificationTaskQueue)
                        .setWorkflowExecutionTimeout(Duration.ofMinutes(2))
                        .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE)
                        .build());
        Map<String, Object> input = toInputMap(workflowId, order, scenario);
        stub.start(input);
        return stub.getResult(Map.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> queryStatus(String workflowId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("workflowId", workflowId);
        try {
            DescribeWorkflowExecutionResponse desc = serviceStubs.blockingStub().describeWorkflowExecution(
                    DescribeWorkflowExecutionRequest.newBuilder()
                            .setNamespace(namespace)
                            .setExecution(WorkflowExecution.newBuilder().setWorkflowId(workflowId).build())
                            .build());
            WorkflowExecutionStatus status = desc.getWorkflowExecutionInfo().getStatus();
            String runId = desc.getWorkflowExecutionInfo().getExecution().getRunId();
            out.put("executionStatus", status.name());
            out.put("runId", runId);
            try {
                WorkflowStub stub = client.newUntypedWorkflowStub(workflowId, Optional.of(runId), Optional.empty());
                Map<String, Object> queryState = (status == WorkflowExecutionStatus.WORKFLOW_EXECUTION_STATUS_COMPLETED)
                        ? stub.getResult(Map.class)
                        : stub.query("getStatus", Map.class);
                if (queryState != null) {
                    out.putAll(queryState);
                }
            } catch (Exception qe) {
                out.put("queryError", qe.getMessage());
            }
        } catch (Exception e) {
            out.put("executionStatus", "NOT_FOUND");
            out.put("queryError", e.getMessage());
        }
        return out;
    }

    @Override
    public boolean isWorkflowRunning(String workflowId) {
        try {
            DescribeWorkflowExecutionResponse desc = serviceStubs.blockingStub().describeWorkflowExecution(
                    DescribeWorkflowExecutionRequest.newBuilder()
                            .setNamespace(namespace)
                            .setExecution(WorkflowExecution.newBuilder().setWorkflowId(workflowId).build())
                            .build());
            return desc.getWorkflowExecutionInfo().getStatus() == WorkflowExecutionStatus.WORKFLOW_EXECUTION_STATUS_RUNNING;
        } catch (Exception e) {
            return false;
        }
    }

    private static Map<String, Object> toInputMap(String workflowId, OrderDocument order, String scenario) {
        Map<String, Object> input = new LinkedHashMap<String, Object>();
        input.put("workflowId", workflowId);
        input.put("orderId", order.getOrderId());
        input.put("customerId", order.getCustomerId());
        input.put("amount", order.getAmount() != null ? order.getAmount().toPlainString() : "0");
        input.put("itemCount", order.getItems() != null ? order.getItems().size() : 0);
        input.put("street", order.getShipTo() != null ? order.getShipTo().getStreet() : "");
        input.put("city", order.getShipTo() != null ? order.getShipTo().getCity() : "");
        input.put("postcode", order.getShipTo() != null ? order.getShipTo().getPostcode() : "");
        input.put("scenario", scenario == null || scenario.isEmpty() ? "HAPPY" : scenario);
        input.put("orderXml", OrderXmlCodec.toXml(order));
        return input;
    }

    public void close() {
        serviceStubs.shutdown();
    }
}
