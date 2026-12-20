package com.lumenpoc.eflow.worker.activity;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;
import java.util.Map;

@ActivityInterface
public interface AddressValidationActivities {
    @ActivityMethod
    Map<String, Object> validateAddress(Map<String, Object> inputs);

    @ActivityMethod
    Map<String, Object> saveValidation(Map<String, Object> inputs);
}
