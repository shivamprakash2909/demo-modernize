package com.lumenpoc.eflow.web.controller;

import com.lumenpoc.eflow.web.handler.PublishOrderNotificationHandler;
import com.lumenpoc.eflow.web.handler.SaveAddressValidationHandler;
import com.lumenpoc.eflow.web.handler.ValidateAddressHandler;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints invoked synchronously by thin activities in eflow-temporal-worker (Section 6.2).
 */
@RestController
@RequestMapping("/api/activities")
public class ActivityRestController {
    private final ValidateAddressHandler validateAddressHandler;
    private final SaveAddressValidationHandler saveAddressValidationHandler;
    private final PublishOrderNotificationHandler publishOrderNotificationHandler;

    public ActivityRestController(
            ValidateAddressHandler validateAddressHandler,
            SaveAddressValidationHandler saveAddressValidationHandler,
            PublishOrderNotificationHandler publishOrderNotificationHandler) {
        this.validateAddressHandler = validateAddressHandler;
        this.saveAddressValidationHandler = saveAddressValidationHandler;
        this.publishOrderNotificationHandler = publishOrderNotificationHandler;
    }

    @PostMapping(value = "/address/validate", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> validateAddress(@RequestBody Map<String, Object> inputs) {
        return validateAddressHandler.execute(inputs);
    }

    @PostMapping(value = "/address/save", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> saveAddressValidation(@RequestBody Map<String, Object> inputs) {
        return saveAddressValidationHandler.execute(inputs);
    }

    @PostMapping(value = "/notification/publish", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> publishNotification(@RequestBody Map<String, Object> inputs) {
        return publishOrderNotificationHandler.execute(inputs);
    }
}
