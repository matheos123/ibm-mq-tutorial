package com.documentprocessor.action.handler;

import com.documentprocessor.action.enums.ActionType;
import com.documentprocessor.messaging.dto.UserActionEvent;

/**
 *  interface for executing a specific user security action.
 */
public interface UserActionHandler {

    /**
     * @return the {@link ActionType} handled by this implementation
     */
    ActionType supports();

    /**
     * Executes the business logic for the given event.
     */
    void handle(UserActionEvent event);
}
