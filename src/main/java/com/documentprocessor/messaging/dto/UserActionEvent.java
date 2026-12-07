package com.documentprocessor.messaging.dto;

import com.documentprocessor.action.dto.UserActionMessage;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * JSON event payload sent and received over IBM MQ.
 * Matches external snake_case structure: {@code { event_id, user_id, name, message: { action, reason } }}.
 */
public class UserActionEvent {

    @Size(max = 255, message = "event_id must not exceed 255 characters")
    @JsonProperty("event_id")
    private String eventId;

    @NotBlank(message = "user_id is required")
    @Size(max = 100, message = "user_id must not exceed 100 characters")
    @JsonProperty("user_id")
    private String userId;

    @NotBlank(message = "name is required")
    @Size(max = 255, message = "name must not exceed 255 characters")
    @JsonProperty("name")
    private String name;

    @NotNull(message = "message is required")
    @Valid
    @JsonProperty("message")
    private UserActionMessage message;

    @JsonProperty("correlation_id")
    private String correlationId;

    @JsonProperty("timestamp")
    private LocalDateTime timestamp;

    public UserActionEvent() {
    }

    public UserActionEvent(String eventId, String userId, String name,
                           UserActionMessage message, String correlationId, LocalDateTime timestamp) {
        this.eventId = eventId;
        this.userId = userId;
        this.name = name;
        this.message = message;
        this.correlationId = correlationId;
        this.timestamp = timestamp;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public UserActionMessage getMessage() {
        return message;
    }

    public void setMessage(UserActionMessage message) {
        this.message = message;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
}
