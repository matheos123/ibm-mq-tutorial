package com.documentprocessor.action.dto;

import com.documentprocessor.action.entity.UserActionRecord;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * REST response DTO representing a persisted user action request.
 */
public class UserActionResponse {

    private UUID id;
    private String eventId;
    private String userId;
    private String name;
    private String actionType;
    private String reason;
    private String status;
    private String correlationId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public UserActionResponse() {
    }

    public UserActionResponse(UUID id, String eventId, String userId, String name,
                              String actionType, String reason, String status,
                              String correlationId, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this.id = id;
        this.eventId = eventId;
        this.userId = userId;
        this.name = name;
        this.actionType = actionType;
        this.reason = reason;
        this.status = status;
        this.correlationId = correlationId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static UserActionResponse fromEntity(UserActionRecord record) {
        if (record == null) {
            return null;
        }
        return new UserActionResponse(
                record.getId(),
                record.getEventId(),
                record.getUserId(),
                record.getUserName(),
                record.getActionType(),
                record.getReason(),
                record.getStatus(),
                record.getCorrelationId(),
                record.getCreatedAt(),
                record.getUpdatedAt()
        );
    }

    public UUID getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getActionType() {
        return actionType;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
