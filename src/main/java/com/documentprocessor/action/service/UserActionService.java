package com.documentprocessor.action.service;

import com.documentprocessor.action.dto.UserActionRequest;
import com.documentprocessor.action.dto.UserActionResponse;
import com.documentprocessor.action.entity.UserActionRecord;
import com.documentprocessor.action.enums.ActionStatus;
import com.documentprocessor.action.repository.UserActionRepository;
import com.documentprocessor.log.entity.ProcessingLog;
import com.documentprocessor.log.repository.ProcessingLogRepository;
import com.documentprocessor.messaging.dto.UserActionEvent;
import com.documentprocessor.messaging.producer.UserActionProducer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Application service for queuing user action events to IBM MQ and querying persisted records.
 */
@Service
public class UserActionService {

    private static final Logger log = LoggerFactory.getLogger(UserActionService.class);

    private final UserActionRepository userActionRepository;
    private final ProcessingLogRepository processingLogRepository;
    private final UserActionProducer userActionProducer;

    public UserActionService(UserActionRepository userActionRepository,
                             ProcessingLogRepository processingLogRepository,
                             UserActionProducer userActionProducer) {
        this.userActionRepository = userActionRepository;
        this.processingLogRepository = processingLogRepository;
        this.userActionProducer = userActionProducer;
    }

    /**
     * Publishes an action request to IBM MQ so it is processed asynchronously by the consumer.
     * Supports repeated submissions of the same {@code event_id} so MQ idempotency can be exercised.
     */
    public UserActionResponse submitAction(UserActionRequest request) {
        String eventId = (request.getEventId() != null && !request.getEventId().isBlank())
                ? request.getEventId().trim()
                : "evt-" + UUID.randomUUID();
        String correlationId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();

        UserActionEvent event = new UserActionEvent(
                eventId,
                request.getUserId(),
                request.getName(),
                request.getMessage(),
                correlationId,
                now
        );

        userActionProducer.sendActionEvent(event);
        log.info("Queued user action eventId={}, userId={}, action={}, correlationId={}",
                eventId, request.getUserId(), request.getMessage().getAction(), correlationId);

        return new UserActionResponse(
                null,
                eventId,
                request.getUserId(),
                request.getName(),
                request.getMessage().getAction().name(),
                request.getMessage().getReason(),
                ActionStatus.PENDING.name(),
                correlationId,
                now,
                now
        );
    }

    @Transactional(readOnly = true)
    public List<UserActionResponse> getAllActions() {
        return userActionRepository.findAll()
                .stream()
                .map(UserActionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserActionResponse getActionById(UUID id) {
        UserActionRecord record = userActionRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("User action not found with ID: " + id));
        return UserActionResponse.fromEntity(record);
    }

    @Transactional(readOnly = true)
    public UserActionResponse getActionByEventId(String eventId) {
        UserActionRecord record = userActionRepository.findByEventId(eventId)
                .orElseThrow(() -> new NoSuchElementException("User action not found with eventId: " + eventId));
        return UserActionResponse.fromEntity(record);
    }

    @Transactional(readOnly = true)
    public List<UserActionResponse> getActionsByUserId(String userId) {
        return userActionRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(UserActionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ProcessingLog> getProcessingLogs(UUID actionRequestId) {
        if (!userActionRepository.existsById(actionRequestId)) {
            throw new NoSuchElementException("User action not found with ID: " + actionRequestId);
        }
        return processingLogRepository.findByActionRequestIdOrderByCreatedAtAsc(actionRequestId);
    }
}
