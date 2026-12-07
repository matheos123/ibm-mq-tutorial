package com.documentprocessor.action.dto;

import com.documentprocessor.action.enums.ActionType;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Nested message object inside the IBM MQ payload describing the requested action.
 */
public class UserActionMessage {

    @NotNull(message = "message.action is required")
    @JsonProperty("action")
    private ActionType action;

    @Size(max = 500, message = "message.reason must not exceed 500 characters")
    @JsonProperty("reason")
    private String reason;

    public UserActionMessage() {
    }

    public UserActionMessage(ActionType action, String reason) {
        this.action = action;
        this.reason = reason;
    }

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
