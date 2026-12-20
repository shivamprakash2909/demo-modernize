package com.lumenpoc.eflow.worker.workflow;

import io.temporal.workflow.QueryMethod;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import java.util.Map;

@WorkflowInterface
public interface AddressValidationWorkflow {
    @WorkflowMethod
    Map<String, Object> execute(Map<String, Object> input);

    @QueryMethod
    Map<String, Object> getStatus();
}
