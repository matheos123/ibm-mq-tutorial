package com.documentprocessor.action.handler;

import com.documentprocessor.action.enums.ActionType;
import com.documentprocessor.messaging.dto.UserActionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Handles {@link ActionType#RESET_PASSWORD} requests.
 */
@Component
public class ResetPasswordHandler implements UserActionHandler {

    private static final Logger log = LoggerFactory.getLogger(ResetPasswordHandler.class);

    @Override
    public ActionType supports() {
        return ActionType.RESET_PASSWORD;
    }

    @Override
    public void handle(UserActionEvent event) {
        log.info("Executing RESET_PASSWORD workflow for userId={}, eventId={}, correlationId={}",
                event.getUserId(), event.getEventId(), event.getCorrelationId());

    }
}
