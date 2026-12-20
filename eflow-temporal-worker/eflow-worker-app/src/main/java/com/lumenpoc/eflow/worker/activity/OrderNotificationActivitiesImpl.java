package com.lumenpoc.eflow.worker.activity;

import java.util.Map;

/**
 * Thin activity implementation: one synchronous REST call to eflow-web, zero business logic.
 */
public class OrderNotificationActivitiesImpl implements OrderNotificationActivities {
    private final WebTierActivityClient client;

    public OrderNotificationActivitiesImpl(WebTierActivityClient client) {
        this.client = client;
    }

    @Override
    public Map<String, Object> publishNotification(Map<String, Object> inputs) {
        return client.post("/api/activities/notification/publish", inputs);
    }
}
