package com.lumenpoc.eflow.web.jms;

import java.util.Map;

/**
 * Outbound messaging port to ActiveMQ Artemis.
 */
public interface ArtemisPublisher {
    void send(String destination, String body, Map<String, String> headers, String correlationId);
}
