package com.lumenpoc.eflow.worker.activity;

import java.util.Map;

/**
 * Thin activity implementation: one synchronous REST call to eflow-web per method, zero business logic.
 */
public class AddressValidationActivitiesImpl implements AddressValidationActivities {
    private final WebTierActivityClient client;

    public AddressValidationActivitiesImpl(WebTierActivityClient client) {
        this.client = client;
    }

    @Override
    public Map<String, Object> validateAddress(Map<String, Object> inputs) {
        return client.post("/api/activities/address/validate", inputs);
    }

    @Override
    public Map<String, Object> saveValidation(Map<String, Object> inputs) {
        return client.post("/api/activities/address/save", inputs);
    }
}
