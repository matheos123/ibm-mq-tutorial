package com.documentprocessor.action.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * REST request DTO for submitting a user action event to IBM MQ.
 */
public class UserActionRequest {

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

    public UserActionRequest() {
    }

    public UserActionRequest(String eventId, String userId, String name, UserActionMessage message) {
        this.eventId = eventId;
        this.userId = userId;
        this.name = name;
        this.message = message;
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
}
