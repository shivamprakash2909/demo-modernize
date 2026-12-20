package com.lumenpoc.eflow.worker.workflow;

import com.lumenpoc.eflow.worker.activity.OrderNotificationActivities;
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

class OrderNotificationWorkflowTest {
    private TestWorkflowEnvironment testEnv;
    private Worker worker;
    private WorkflowClient client;
    private OrderNotificationActivities activities;

    @BeforeEach
    void setUp() {
        testEnv = TestWorkflowEnvironment.newInstance();
        worker = testEnv.newWorker("notification");
        worker.registerWorkflowImplementationTypes(OrderNotificationWorkflowImpl.class);
        activities = Mockito.mock(OrderNotificationActivities.class, Mockito.withSettings().withoutAnnotations());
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
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("outcome", "NOTIFIED");
        res.put("notificationXml", "<notification order-id=\"ORD-WF-02-HAPPY\"/>");
        when(activities.publishNotification(anyMap())).thenReturn(res);

        OrderNotificationWorkflow wf = client.newWorkflowStub(OrderNotificationWorkflow.class,
                WorkflowOptions.newBuilder().setTaskQueue("notification").setWorkflowId("WF-02-HAPPY").build());
        Map<String, Object> out = wf.execute(input("ORD-WF-02-HAPPY", "HAPPY"));
        assertEquals("COMPLETED", out.get("finalStatus"));
        assertEquals("NOTIFIED", out.get("outcome"));

        History history = testEnv.getWorkflowService().blockingStub()
                .getWorkflowExecutionHistory(io.temporal.api.workflowservice.v1.GetWorkflowExecutionHistoryRequest.newBuilder()
                        .setNamespace(testEnv.getNamespace())
                        .setExecution(WorkflowExecution.newBuilder().setWorkflowId("WF-02-HAPPY").build())
                        .build())
                .getHistory();
        WorkflowReplayer.replayWorkflowExecution(
                new WorkflowExecutionHistory(history), OrderNotificationWorkflowImpl.class);
    }

    @Test
    void downstreamFailRetriesThreeTimesAndReturnsNotSent() {
        when(activities.publishNotification(anyMap())).thenThrow(new RuntimeException("Broker unavailable"));

        OrderNotificationWorkflow wf = client.newWorkflowStub(OrderNotificationWorkflow.class,
                WorkflowOptions.newBuilder().setTaskQueue("notification").setWorkflowId("WF-02-DOWNSTREAM_FAIL").build());
        Map<String, Object> out = wf.execute(input("ORD-WF-02-DOWNSTREAM_FAIL", "DOWNSTREAM_FAIL"));
        assertEquals("FAILED", out.get("finalStatus"));
        assertEquals("NOTIFICATION_NOT_SENT", out.get("outcome"));
        verify(activities, times(3)).publishNotification(anyMap());
    }

    private static Map<String, Object> input(String orderId, String scenario) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("orderId", orderId);
        m.put("scenario", scenario);
        return m;
    }
}
