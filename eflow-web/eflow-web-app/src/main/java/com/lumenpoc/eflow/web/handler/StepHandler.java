package com.lumenpoc.eflow.web.handler;

import java.util.Map;

/**
 * Handler contract (Section 6.1): accepts generic input map parsed from an activity REST call and executes one business step.
 */
public interface StepHandler {
    Map<String, Object> execute(Map<String, Object> inputs);
}
