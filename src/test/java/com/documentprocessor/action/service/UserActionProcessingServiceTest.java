package com.documentprocessor.action.service;

import com.documentprocessor.action.dto.UserActionMessage;
import com.documentprocessor.action.entity.UserActionRecord;
import com.documentprocessor.action.enums.ActionStatus;
import com.documentprocessor.action.enums.ActionType;
import com.documentprocessor.action.handler.ResetPasswordHandler;
import com.documentprocessor.action.handler.ResetPinHandler;
import com.documentprocessor.action.repository.UserActionRepository;
import com.documentprocessor.log.entity.ProcessingLog;
import com.documentprocessor.log.repository.ProcessingLogRepository;
import com.documentprocessor.messaging.dto.UserActionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserActionProcessingServiceTest {

    @Mock
    private UserActionRepository userActionRepository;

    @Mock
    private ProcessingLogRepository processingLogRepository;

    @Mock
    private JmsTemplate jmsTemplate;

    @Spy
    private ResetPinHandler resetPinHandler = new ResetPinHandler();

    @Spy
    private ResetPasswordHandler resetPasswordHandler = new ResetPasswordHandler();

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    private UserActionProcessingService service;

    @BeforeEach
    void setUp() {
        service = new UserActionProcessingService(
                userActionRepository,
                processingLogRepository,
                List.of(resetPinHandler, resetPasswordHandler),
                jmsTemplate,
                objectMapper,
                "DOCUMENT.SUCCESS.QUEUE"
        );
    }

    @Test
    @DisplayName("processEvent should route RESET_PIN, mark COMPLETED, log audit trail, and publish success event")
    void processEvent_ResetPin_Success() {
        UserActionEvent event = new UserActionEvent(
                "evt-100",
                "u-12345",
                "Matheos",
                new UserActionMessage(ActionType.RESET_PIN, "User requested via app"),
                "corr-100",
                LocalDateTime.now()
        );

        when(userActionRepository.findByEventId("evt-100")).thenReturn(Optional.empty());
        when(userActionRepository.save(any(UserActionRecord.class))).thenAnswer(inv -> {
            UserActionRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(UUID.randomUUID());
            }
            return r;
        });

        service.processEvent(event, "ID:msg-1", 1);

        verify(resetPinHandler, times(1)).handle(event);
        verify(resetPasswordHandler, never()).handle(any());

        ArgumentCaptor<UserActionRecord> recordCaptor = ArgumentCaptor.forClass(UserActionRecord.class);
        verify(userActionRepository, times(2)).save(recordCaptor.capture());
        assertThat(recordCaptor.getValue().getStatus()).isEqualTo(ActionStatus.COMPLETED.name());

        verify(processingLogRepository, times(2)).save(any(ProcessingLog.class));
        verify(jmsTemplate, times(1)).convertAndSend(
                eq("DOCUMENT.SUCCESS.QUEUE"),
                anyString(),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    @DisplayName("processEvent should route RESET_PASSWORD to ResetPasswordHandler")
    void processEvent_ResetPassword_Success() {
        UserActionEvent event = new UserActionEvent(
                "evt-101",
                "u-67890",
                "Matheos",
                new UserActionMessage(ActionType.RESET_PASSWORD, "Forgot password"),
                "corr-101",
                LocalDateTime.now()
        );

        when(userActionRepository.findByEventId("evt-101")).thenReturn(Optional.empty());
        when(userActionRepository.save(any(UserActionRecord.class))).thenAnswer(inv -> {
            UserActionRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(UUID.randomUUID());
            }
            return r;
        });

        service.processEvent(event, "ID:msg-2", 1);

        verify(resetPasswordHandler, times(1)).handle(event);
        verify(resetPinHandler, never()).handle(any());
    }

    @Test
    @DisplayName("processEvent should ignore duplicate COMPLETED events (idempotency)")
    void processEvent_DuplicateCompleted_Ignored() {
        UserActionRecord existing = new UserActionRecord(
                "evt-dup", "u-12345", "Matheos",
                ActionType.RESET_PIN.name(), "Retry delivery",
                ActionStatus.COMPLETED.name(), "corr-dup"
        );
        existing.setId(UUID.randomUUID());

        when(userActionRepository.findByEventId("evt-dup")).thenReturn(Optional.of(existing));

        UserActionEvent duplicateEvent = new UserActionEvent(
                "evt-dup",
                "u-12345",
                "Matheos",
                new UserActionMessage(ActionType.RESET_PIN, "Retry delivery"),
                "corr-dup",
                LocalDateTime.now()
        );

        service.processEvent(duplicateEvent, "ID:msg-dup", 2);

        verify(resetPinHandler, never()).handle(any());
        verify(resetPasswordHandler, never()).handle(any());
        verify(userActionRepository, never()).save(any());
        verify(jmsTemplate, never()).convertAndSend(anyString(), anyString(), any(MessagePostProcessor.class));

        ArgumentCaptor<ProcessingLog> logCaptor = ArgumentCaptor.forClass(ProcessingLog.class);
        verify(processingLogRepository, times(1)).save(logCaptor.capture());
        assertThat(logCaptor.getValue().getErrorMessage()).contains("Duplicate event ignored");
    }

    @Test
    @DisplayName("processEvent should throw RuntimeException on simulated transient error")
    void processEvent_SimulatedTransientError_Throws() {
        UserActionEvent event = new UserActionEvent(
                "evt-err",
                "u-999",
                "Matheos",
                new UserActionMessage(ActionType.RESET_PIN, "simulate_error"),
                "corr-err",
                LocalDateTime.now()
        );

        when(userActionRepository.findByEventId("evt-err")).thenReturn(Optional.empty());
        when(userActionRepository.save(any(UserActionRecord.class))).thenAnswer(inv -> {
            UserActionRecord r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            return r;
        });

        assertThatThrownBy(() -> service.processEvent(event, "ID:msg-err", 1))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated transient downstream failure");
    }
}
