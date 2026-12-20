package com.lumenpoc.eflow.web.jms;

import java.util.Map;
import javax.jms.ConnectionFactory;
import javax.jms.Message;
import javax.jms.TextMessage;
import org.springframework.jms.core.JmsTemplate;

/**
 * Pooled Artemis JMS publisher using Spring JmsTemplate.
 */
public class ArtemisJmsPublisher implements ArtemisPublisher {
    private final JmsTemplate jmsTemplate;

    public ArtemisJmsPublisher(ConnectionFactory connectionFactory) {
        this.jmsTemplate = new JmsTemplate(connectionFactory);
        this.jmsTemplate.setDeliveryPersistent(true);
    }

    @Override
    public void send(String destination, String body, Map<String, String> headers, String correlationId) {
        jmsTemplate.send(destination, session -> {
            TextMessage msg = session.createTextMessage(body);
            if (correlationId != null && !correlationId.isEmpty()) {
                msg.setJMSCorrelationID(correlationId);
            }
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getValue() != null) {
                        msg.setStringProperty(e.getKey(), e.getValue());
                    }
                }
            }
            msg.setLongProperty("eflowTimestamp", System.currentTimeMillis());
            return msg;
        });
    }

    public static String extractCorrelationId(Message msg) {
        try {
            return msg.getJMSCorrelationID();
        } catch (Exception e) {
            return null;
        }
    }
}
