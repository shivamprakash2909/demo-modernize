package com.lumenpoc.eflow.worker.bootstrap;

import com.lumenpoc.eflow.worker.activity.AddressValidationActivitiesImpl;
import com.lumenpoc.eflow.worker.activity.OrderNotificationActivitiesImpl;
import com.lumenpoc.eflow.worker.activity.WebTierActivityClient;
import com.lumenpoc.eflow.worker.workflow.AddressValidationWorkflowImpl;
import com.lumenpoc.eflow.worker.workflow.OrderNotificationWorkflowImpl;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowClientOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Registers Temporal workflows and thin activities on task queues "address" and "notification".
 */
public class WorkerBootstrap {
    private static final Logger LOG = LogManager.getLogger(WorkerBootstrap.class);

    private final String temporalAddress;
    private final String namespace;
    private final String webBaseUrl;
    private final String addressTaskQueue;
    private final String notificationTaskQueue;

    private WorkflowServiceStubs serviceStubs;
    private WorkerFactory factory;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private Thread connectThread;

    public WorkerBootstrap() {
        this.temporalAddress = env("TEMPORAL_ADDRESS", "temporal:7233");
        this.namespace = env("TEMPORAL_NAMESPACE", "default");
        this.webBaseUrl = env("EFLOW_WEB_BASE_URL", "http://eflow-web:8080");
        this.addressTaskQueue = env("TASK_QUEUE_ADDRESS", "address");
        this.notificationTaskQueue = env("TASK_QUEUE_NOTIFICATION", "notification");
    }

    public void startAsync() {
        connectThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        startBlocking();
                        return;
                    } catch (Exception e) {
                        LOG.warn("Waiting for Temporal server at {} ({})", temporalAddress, e.getMessage());
                        try {
                            Thread.sleep(3000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }
            }
        }, "temporal-worker-init");
        connectThread.setDaemon(true);
        connectThread.start();
    }

    public synchronized void startBlocking() {
        if (running.get()) {
            return;
        }
        serviceStubs = WorkflowServiceStubs.newServiceStubs(
                WorkflowServiceStubsOptions.newBuilder().setTarget(temporalAddress).build());
        // Verify connectivity before starting workers
        serviceStubs.blockingStub().getSystemInfo(io.temporal.api.workflowservice.v1.GetSystemInfoRequest.getDefaultInstance());

        WorkflowClient client = WorkflowClient.newInstance(serviceStubs,
                WorkflowClientOptions.newBuilder().setNamespace(namespace).build());
        factory = WorkerFactory.newInstance(client);

        WebTierActivityClient activityClient = new WebTierActivityClient(webBaseUrl);

        Worker addressWorker = factory.newWorker(addressTaskQueue);
        addressWorker.registerWorkflowImplementationTypes(AddressValidationWorkflowImpl.class);
        addressWorker.registerActivitiesImplementations(new AddressValidationActivitiesImpl(activityClient));

        Worker notifWorker = factory.newWorker(notificationTaskQueue);
        notifWorker.registerWorkflowImplementationTypes(OrderNotificationWorkflowImpl.class);
        notifWorker.registerActivitiesImplementations(new OrderNotificationActivitiesImpl(activityClient));

        factory.start();
        running.set(true);
        LOG.info("Temporal workers started on {} (namespace={}, queues=[{}, {}])",
                temporalAddress, namespace, addressTaskQueue, notificationTaskQueue);
    }

    public synchronized void stop() {
        if (connectThread != null) {
            connectThread.interrupt();
        }
        if (factory != null) {
            factory.shutdown();
        }
        if (serviceStubs != null) {
            serviceStubs.shutdown();
        }
        running.set(false);
    }

    public boolean isRunning() {
        return running.get();
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        if (v == null || v.trim().isEmpty()) {
            v = System.getProperty(key);
        }
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }
}
