package com.documentprocessor.action.service;

import com.documentprocessor.action.entity.UserActionRecord;
import com.documentprocessor.action.enums.ActionStatus;
import com.documentprocessor.action.enums.ActionType;
import com.documentprocessor.action.handler.UserActionHandler;
import com.documentprocessor.action.repository.UserActionRepository;
import com.documentprocessor.log.entity.ProcessingLog;
import com.documentprocessor.log.repository.ProcessingLogRepository;
import com.documentprocessor.messaging.dto.UserActionEvent;
import jakarta.jms.DeliveryMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Processes parsed {@link UserActionEvent} messages from IBM MQ with:
 * - Idempotency protection via {@code event_id}
 * - Strategy-based action routing ({@link UserActionHandler})
 * - PostgreSQL audit logging
 * - Completion event publishing to {@code DOCUMENT.SUCCESS.QUEUE}
 */
@Service
public class UserActionProcessingService {

    private static final Logger log = LoggerFactory.getLogger(UserActionProcessingService.class);

    private final UserActionRepository userActionRepository;
    private final ProcessingLogRepository processingLogRepository;
    private final Map<ActionType, UserActionHandler> handlers;
    private final JmsTemplate jmsTemplate;
    private final ObjectMapper objectMapper;
    private final String successQueue;

    public UserActionProcessingService(
            UserActionRepository userActionRepository,
            ProcessingLogRepository processingLogRepository,
            List<UserActionHandler> handlerList,
            JmsTemplate jmsTemplate,
            ObjectMapper objectMapper,
            @Value("${app.mq.queues.success:DOCUMENT.SUCCESS.QUEUE}") String successQueue) {
        this.userActionRepository = userActionRepository;
        this.processingLogRepository = processingLogRepository;
        this.handlers = new EnumMap<>(ActionType.class);
        for (UserActionHandler handler : handlerList) {
            this.handlers.put(handler.supports(), handler);
        }
        this.jmsTemplate = jmsTemplate;
        this.objectMapper = objectMapper;
        this.successQueue = successQueue;
    }

    /**
     * Validates idempotency, persists state transitions, routes to the action handler,
     * and publishes a completion event to IBM MQ.
     */
    @Transactional
    public void processEvent(UserActionEvent event, String messageId, int retryCount) {
        String eventId = resolveEventId(event, messageId);
        event.setEventId(eventId);
        ActionType actionType = event.getMessage().getAction();
        String reason = event.getMessage().getReason();

        log.info("Processing user action: eventId={}, userId={}, action={}, correlationId={}, retryCount={}",
                eventId, event.getUserId(), actionType, event.getCorrelationId(), retryCount);

        Optional<UserActionRecord> existingOpt = userActionRepository.findByEventId(eventId);
        if (existingOpt.isPresent() && ActionStatus.COMPLETED.name().equals(existingOpt.get().getStatus())) {
            UserActionRecord existing = existingOpt.get();
            log.warn("Duplicate event ignored (idempotent): eventId={} is already COMPLETED", eventId);
            saveAuditLog(existing.getId(), messageId, event.getCorrelationId(),
                    ActionStatus.COMPLETED.name(), retryCount, "Duplicate event ignored: already completed");
            return;
        }

        UserActionRecord record = existingOpt.orElseGet(() -> new UserActionRecord(
                eventId,
                event.getUserId(),
                event.getName(),
                actionType.name(),
                reason,
                ActionStatus.PROCESSING.name(),
                event.getCorrelationId()
        ));
        record.setStatus(ActionStatus.PROCESSING.name());
        record.setCorrelationId(event.getCorrelationId());
        UserActionRecord savedRecord = userActionRepository.save(record);

        saveAuditLog(savedRecord.getId(), messageId, event.getCorrelationId(),
                ActionStatus.PROCESSING.name(), retryCount, null);

        if (isSimulatedTransientFailure(reason)) {
            throw new RuntimeException("Simulated transient downstream failure for eventId=" + eventId);
        }

        UserActionHandler handler = handlers.get(actionType);
        if (handler == null) {
            String error = "No handler registered for action: " + actionType;
            log.error(error);
            savedRecord.setStatus(ActionStatus.FAILED.name());
            userActionRepository.save(savedRecord);
            saveAuditLog(savedRecord.getId(), messageId, event.getCorrelationId(),
                    ActionStatus.FAILED.name(), retryCount, error);
            return;
        }

        handler.handle(event);

        savedRecord.setStatus(ActionStatus.COMPLETED.name());
        userActionRepository.save(savedRecord);
        saveAuditLog(savedRecord.getId(), messageId, event.getCorrelationId(),
                ActionStatus.COMPLETED.name(), retryCount, null);

        publishSuccessEvent(event, savedRecord.getId());
        log.info("Completed user action: eventId={}, recordId={}, action={}",
                eventId, savedRecord.getId(), actionType);
    }

    private String resolveEventId(UserActionEvent event, String messageId) {
        if (event.getEventId() != null && !event.getEventId().isBlank()) {
            return event.getEventId().trim();
        }
        if (messageId != null && !messageId.isBlank()) {
            return messageId.trim();
        }
        return "evt-" + UUID.randomUUID();
    }

    private boolean isSimulatedTransientFailure(String reason) {
        return reason != null && reason.toLowerCase(Locale.ROOT).contains("simulate_error");
    }

    private void saveAuditLog(UUID actionRequestId, String messageId, String correlationId,
                              String status, int retryCount, String errorMessage) {
        processingLogRepository.save(new ProcessingLog(
                actionRequestId,
                messageId,
                correlationId,
                status,
                retryCount,
                errorMessage
        ));
    }

    private void publishSuccessEvent(UserActionEvent event, UUID recordId) {
        Map<String, Object> completionPayload = Map.of(
                "record_id", recordId.toString(),
                "event_id", event.getEventId(),
                "user_id", event.getUserId(),
                "action", event.getMessage().getAction().name(),
                "status", ActionStatus.COMPLETED.name(),
                "completed_at", LocalDateTime.now().toString()
        );
        String json = objectMapper.writeValueAsString(completionPayload);

        jmsTemplate.convertAndSend(successQueue, json, jmsMsg -> {
            if (event.getCorrelationId() != null) {
                jmsMsg.setJMSCorrelationID(event.getCorrelationId());
            }
            jmsMsg.setJMSDeliveryMode(DeliveryMode.PERSISTENT);
            jmsMsg.setStringProperty("eventId", event.getEventId());
            jmsMsg.setStringProperty("userId", event.getUserId());
            jmsMsg.setStringProperty("status", ActionStatus.COMPLETED.name());
            return jmsMsg;
        });
    }
}
