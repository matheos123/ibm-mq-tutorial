package com.documentprocessor.messaging.consumer;

import com.documentprocessor.action.service.UserActionProcessingService;
import com.documentprocessor.messaging.dto.UserActionEvent;
import jakarta.jms.BytesMessage;
import jakarta.jms.DeliveryMode;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Listens to IBM MQ for raw JSON user action messages.
 * Distinguishes non-retryable payload errors (routed immediately to back out/DLQ)
 * from transient runtime errors (retried up to {@code backoutThreshold} before routing to back out).
 */
@Component
public class UserActionConsumer {

    private static final Logger log = LoggerFactory.getLogger(UserActionConsumer.class);

    private final UserActionProcessingService processingService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final JmsTemplate jmsTemplate;
    private final String backoutQueue;
    private final int backoutThreshold;

    public UserActionConsumer(
            UserActionProcessingService processingService,
            ObjectMapper objectMapper,
            Validator validator,
            JmsTemplate jmsTemplate,
            @Value("${app.mq.queues.backout:DOCUMENT.BACKOUT.QUEUE}") String backoutQueue,
            @Value("${app.mq.backout-threshold:3}") int backoutThreshold) {
        this.processingService = processingService;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.jmsTemplate = jmsTemplate;
        this.backoutQueue = backoutQueue;
        this.backoutThreshold = backoutThreshold;
    }

    @JmsListener(
            destination = "${app.mq.queues.request:DOCUMENT.REQUEST.QUEUE}",
            containerFactory = "jmsListenerContainerFactory"
    )
    public void receiveMessage(Message jmsMessage) throws JMSException {
        String messageId = jmsMessage.getJMSMessageID();
        String correlationId = resolveCorrelationId(jmsMessage);
        int deliveryCount = jmsMessage.propertyExists("JMSXDeliveryCount")
                ? jmsMessage.getIntProperty("JMSXDeliveryCount")
                : 1;

        String rawPayload;
        try {
            rawPayload = extractTextPayload(jmsMessage);
        } catch (IllegalArgumentException ex) {
            log.error("Unsupported JMS message payload for messageId={}: {}", messageId, ex.getMessage());
            routeToBackoutQueue("<unreadable-payload>", messageId, correlationId, deliveryCount, "INVALID_PAYLOAD", ex.getMessage());
            return;
        }

        UserActionEvent event;
        try {
            event = parseAndValidate(rawPayload, correlationId);
        } catch (JacksonException | IllegalArgumentException ex) {
            log.error("Malformed or invalid JSON payload received (messageId={}): {}. Routing directly to backout queue.",
                    messageId, ex.getMessage());
            routeToBackoutQueue(rawPayload, messageId, correlationId, deliveryCount, "INVALID_PAYLOAD", ex.getMessage());
            return;
        }

        try {
            processingService.processEvent(event, messageId, deliveryCount);
        } catch (RuntimeException ex) {
            if (deliveryCount >= backoutThreshold) {
                log.warn("Message reached backout threshold ({}/{}): messageId={}, eventId={}. Routing to backout queue='{}'",
                        deliveryCount, backoutThreshold, messageId, event.getEventId(), backoutQueue);
                routeToBackoutQueue(rawPayload, messageId, correlationId, deliveryCount, "MAX_RETRIES_EXCEEDED", ex.getMessage());
                return;
            }
            log.error("Transient failure processing messageId={}, eventId={}, attempt={}/{}. Triggering rollback: {}",
                    messageId, event.getEventId(), deliveryCount, backoutThreshold, ex.getMessage());
            throw ex;
        }
    }

    private UserActionEvent parseAndValidate(String rawPayload, String correlationId) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new IllegalArgumentException("Message payload is empty");
        }

        UserActionEvent event = objectMapper.readValue(rawPayload, UserActionEvent.class);

        Set<ConstraintViolation<UserActionEvent>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new IllegalArgumentException("Payload validation failed: " + details);
        }

        if (event.getCorrelationId() == null || event.getCorrelationId().isBlank()) {
            event.setCorrelationId(correlationId);
        }
        return event;
    }

    private String extractTextPayload(Message jmsMessage) throws JMSException {
        if (jmsMessage instanceof TextMessage textMessage) {
            return textMessage.getText();
        }
        if (jmsMessage instanceof BytesMessage bytesMessage) {
            long length = bytesMessage.getBodyLength();
            byte[] bytes = new byte[(int) length];
            bytesMessage.readBytes(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        }
        throw new IllegalArgumentException("Unsupported JMS message type: " + jmsMessage.getClass().getSimpleName());
    }

    private String resolveCorrelationId(Message jmsMessage) throws JMSException {
        String correlationId = jmsMessage.getJMSCorrelationID();
        return (correlationId != null && !correlationId.isBlank())
                ? correlationId
                : UUID.randomUUID().toString();
    }

    private void routeToBackoutQueue(String rawPayload, String messageId, String correlationId,
                                     int deliveryCount, String failureType, String failureReason) {
        jmsTemplate.convertAndSend(backoutQueue, rawPayload != null ? rawPayload : "", jmsMsg -> {
            if (correlationId != null) {
                jmsMsg.setJMSCorrelationID(correlationId);
            }
            jmsMsg.setJMSDeliveryMode(DeliveryMode.PERSISTENT);
            jmsMsg.setStringProperty("originalMessageId", messageId != null ? messageId : "");
            jmsMsg.setIntProperty("deliveryCount", deliveryCount);
            jmsMsg.setStringProperty("failureType", failureType);
            jmsMsg.setStringProperty("failureReason", failureReason != null ? failureReason : "Processing failed");
            return jmsMsg;
        });
    }
}
