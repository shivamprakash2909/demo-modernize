package com.lumenpoc.eflow.worker.workflow;

import com.lumenpoc.eflow.worker.activity.AddressValidationActivities;
import io.temporal.api.common.v1.WorkflowExecution;
import io.temporal.api.history.v1.History;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.common.WorkflowExecutionHistory;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.testing.WorkflowReplayer;
import io.temporal.worker.Worker;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.*;

class AddressValidationWorkflowTest {
    private TestWorkflowEnvironment testEnv;
    private Worker worker;
    private WorkflowClient client;
    private AddressValidationActivities activities;

    @BeforeEach
    void setUp() {
        testEnv = TestWorkflowEnvironment.newInstance();
        worker = testEnv.newWorker("address");
        worker.registerWorkflowImplementationTypes(AddressValidationWorkflowImpl.class);
        activities = Mockito.mock(AddressValidationActivities.class, Mockito.withSettings().withoutAnnotations());
        worker.registerActivitiesImplementations(activities);
        testEnv.start();
        client = testEnv.getWorkflowClient();
    }

    @AfterEach
    void tearDown() {
        testEnv.close();
    }

    @Test
    void happyAndReplay() throws Exception {
        Map<String, Object> val = new LinkedHashMap<String, Object>();
        val.put("available", Boolean.TRUE);
        val.put("status", "VALID");
        val.put("normalized", "1 MAIN ST, SPRINGFIELD 12345");
        when(activities.validateAddress(anyMap())).thenReturn(val);

        Map<String, Object> save = new LinkedHashMap<String, Object>();
        save.put("outcome", "VALID");
        save.put("replyXml", "<addressValidationReply><status>VALID</status></addressValidationReply>");
        when(activities.saveValidation(anyMap())).thenReturn(save);

        AddressValidationWorkflow wf = client.newWorkflowStub(AddressValidationWorkflow.class,
                WorkflowOptions.newBuilder().setTaskQueue("address").setWorkflowId("WF-01-HAPPY").build());
        Map<String, Object> out = wf.execute(input("ORD-WF-01-HAPPY", "HAPPY"));
        assertEquals("COMPLETED", out.get("finalStatus"));
        assertEquals("VALID", out.get("outcome"));

        // Temporal Replay verification from real event history
        History history = testEnv.getWorkflowService().blockingStub()
                .getWorkflowExecutionHistory(io.temporal.api.workflowservice.v1.GetWorkflowExecutionHistoryRequest.newBuilder()
                        .setNamespace(testEnv.getNamespace())
                        .setExecution(WorkflowExecution.newBuilder().setWorkflowId("WF-01-HAPPY").build())
                        .build())
                .getHistory();
        WorkflowReplayer.replayWorkflowExecution(
                new WorkflowExecutionHistory(history), AddressValidationWorkflowImpl.class);
    }

    @Test
    void rejectScenarioReturnsInvalidAddress() {
        Map<String, Object> val = new LinkedHashMap<String, Object>();
        val.put("available", Boolean.TRUE);
        val.put("status", "INVALID");
        val.put("normalized", "1 MAIN ST, SPRINGFIELD 12345");
        when(activities.validateAddress(anyMap())).thenReturn(val);

        Map<String, Object> save = new LinkedHashMap<String, Object>();
        save.put("outcome", "INVALID_ADDRESS");
        when(activities.saveValidation(anyMap())).thenReturn(save);

        AddressValidationWorkflow wf = client.newWorkflowStub(AddressValidationWorkflow.class,
                WorkflowOptions.newBuilder().setTaskQueue("address").setWorkflowId("WF-01-REJECT").build());
        Map<String, Object> out = wf.execute(input("ORD-WF-01-REJECT", "REJECT"));
        assertEquals("COMPLETED", out.get("finalStatus"));
        assertEquals("INVALID_ADDRESS", out.get("outcome"));
    }

    @Test
    void downstreamFailAndTimeoutDoNotRetryAndSkipSave() {
        when(activities.validateAddress(anyMap())).thenThrow(new RuntimeException("SOAP_TIMEOUT"));

        AddressValidationWorkflow wf = client.newWorkflowStub(AddressValidationWorkflow.class,
                WorkflowOptions.newBuilder().setTaskQueue("address").setWorkflowId("WF-01-TIMEOUT").build());
        Map<String, Object> out = wf.execute(input("ORD-WF-01-TIMEOUT", "TIMEOUT"));
        assertEquals("FAILED", out.get("finalStatus"));
        assertEquals("VALIDATION_UNAVAILABLE", out.get("outcome"));
        verify(activities, times(1)).validateAddress(anyMap());
        verify(activities, never()).saveValidation(anyMap());
    }

    private static Map<String, Object> input(String orderId, String scenario) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("orderId", orderId);
        m.put("scenario", scenario);
        return m;
    }
}
