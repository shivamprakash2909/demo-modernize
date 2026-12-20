package com.lumenpoc.eflow.worker.activity;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;
import java.util.Map;

@ActivityInterface
public interface OrderNotificationActivities {
    @ActivityMethod
    Map<String, Object> publishNotification(Map<String, Object> inputs);
}
