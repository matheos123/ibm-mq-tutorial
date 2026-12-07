package com.documentprocessor.messaging.producer;

import com.documentprocessor.messaging.dto.UserActionEvent;
import jakarta.jms.DeliveryMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * Publishes {@link UserActionEvent} payloads as raw JSON TextMessages to IBM MQ.
 */
@Component
public class UserActionProducer {

    private static final Logger log = LoggerFactory.getLogger(UserActionProducer.class);

    private final JmsTemplate jmsTemplate;
    private final ObjectMapper objectMapper;
    private final String requestQueue;

    public UserActionProducer(
            JmsTemplate jmsTemplate,
            ObjectMapper objectMapper,
            @Value("${app.mq.queues.request:DOCUMENT.REQUEST.QUEUE}") String requestQueue) {
        this.jmsTemplate = jmsTemplate;
        this.objectMapper = objectMapper;
        this.requestQueue = requestQueue;
    }

    /**
     * Serializes the event as JSON and sends it persistently to the IBM MQ request queue.
     */
    public void sendActionEvent(UserActionEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("UserActionEvent cannot be null");
        }
        if (event.getCorrelationId() == null || event.getCorrelationId().isBlank()) {
            event.setCorrelationId(UUID.randomUUID().toString());
        }

        String jsonPayload = objectMapper.writeValueAsString(event);

        log.info("Publishing user action event to queue={}: eventId={}, userId={}, action={}, correlationId={}",
                requestQueue,
                event.getEventId(),
                event.getUserId(),
                event.getMessage() != null ? event.getMessage().getAction() : null,
                event.getCorrelationId());

        jmsTemplate.convertAndSend(requestQueue, jsonPayload, jmsMessage -> {
            jmsMessage.setJMSCorrelationID(event.getCorrelationId());
            jmsMessage.setJMSDeliveryMode(DeliveryMode.PERSISTENT);
            if (event.getEventId() != null) {
                jmsMessage.setStringProperty("eventId", event.getEventId());
            }
            jmsMessage.setStringProperty("userId", event.getUserId());
            if (event.getMessage() != null && event.getMessage().getAction() != null) {
                jmsMessage.setStringProperty("actionType", event.getMessage().getAction().name());
            }
            return jmsMessage;
        });
    }
}
