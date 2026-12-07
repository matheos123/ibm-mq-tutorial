package com.documentprocessor.messaging.consumer;

import com.documentprocessor.action.enums.ActionType;
import com.documentprocessor.action.service.UserActionProcessingService;
import com.documentprocessor.messaging.dto.UserActionEvent;
import jakarta.jms.TextMessage;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserActionConsumerTest {

    @Mock
    private UserActionProcessingService processingService;

    @Mock
    private JmsTemplate jmsTemplate;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private UserActionConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new UserActionConsumer(
                processingService,
                objectMapper,
                validator,
                jmsTemplate,
                "DOCUMENT.BACKOUT.QUEUE",
                3
        );
    }

    @Test
    @DisplayName("receiveMessage should parse snake_case JSON and flexible action aliases")
    void receiveMessage_ValidRawJson_ParsesAndProcesses() throws Exception {
        String rawJson = """
                {
                  "event_id": "evt-42",
                  "user_id": "u-12345",
                  "name": "Matheos",
                  "message": {
                    "action": "reset pass",
                    "reason": "User forgot password"
                  }
                }
                """;

        TextMessage jmsMessage = mockTextMessage(rawJson, "ID:123", "corr-42", 1);

        consumer.receiveMessage(jmsMessage);

        ArgumentCaptor<UserActionEvent> eventCaptor = ArgumentCaptor.forClass(UserActionEvent.class);
        verify(processingService, times(1)).processEvent(eventCaptor.capture(), eq("ID:123"), eq(1));

        UserActionEvent parsed = eventCaptor.getValue();
        assertThat(parsed.getEventId()).isEqualTo("evt-42");
        assertThat(parsed.getUserId()).isEqualTo("u-12345");
        assertThat(parsed.getName()).isEqualTo("Matheos");
        assertThat(parsed.getCorrelationId()).isEqualTo("corr-42");
        assertThat(parsed.getMessage().getAction()).isEqualTo(ActionType.RESET_PASSWORD);
    }

    @Test
    @DisplayName("receiveMessage should route malformed JSON straight to backout queue without retrying")
    void receiveMessage_MalformedJson_RoutesToBackoutImmediately() throws Exception {
        TextMessage jmsMessage = mockTextMessage("{not-valid-json", "ID:bad", "corr-bad", 1);

        consumer.receiveMessage(jmsMessage);

        verify(processingService, never()).processEvent(any(), anyString(), anyInt());
        verify(jmsTemplate, times(1)).convertAndSend(
                eq("DOCUMENT.BACKOUT.QUEUE"),
                eq("{not-valid-json"),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    @DisplayName("receiveMessage should route invalid payload (missing user_id) straight to backout queue")
    void receiveMessage_MissingRequiredField_RoutesToBackoutImmediately() throws Exception {
        String missingUserIdJson = """
                {
                  "event_id": "evt-invalid",
                  "name": "Matheos",
                  "message": {
                    "action": "RESET_PIN"
                  }
                }
                """;
        TextMessage jmsMessage = mockTextMessage(missingUserIdJson, "ID:inv", "corr-inv", 1);

        consumer.receiveMessage(jmsMessage);

        verify(processingService, never()).processEvent(any(), anyString(), anyInt());
        verify(jmsTemplate, times(1)).convertAndSend(
                eq("DOCUMENT.BACKOUT.QUEUE"),
                eq(missingUserIdJson),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    @DisplayName("receiveMessage should rethrow transient errors below threshold and move to backout at threshold")
    void receiveMessage_TransientFailure_RetriesThenBackout() throws Exception {
        String validJson = """
                {
                  "event_id": "evt-retry",
                  "user_id": "u-123",
                  "name": "Matheos",
                  "message": { "action": "RESET_PIN", "reason": "simulate_error" }
                }
                """;

        doThrow(new RuntimeException("DB connection timeout"))
                .when(processingService).processEvent(any(), anyString(), anyInt());

        TextMessage attempt1 = mockTextMessage(validJson, "ID:r1", "corr-r", 1);
        assertThatThrownBy(() -> consumer.receiveMessage(attempt1))
                .isInstanceOf(RuntimeException.class);
        verify(jmsTemplate, never()).convertAndSend(anyString(), anyString(), any(MessagePostProcessor.class));

        TextMessage attempt3 = mockTextMessage(validJson, "ID:r1", "corr-r", 3);
        consumer.receiveMessage(attempt3);
        verify(jmsTemplate, times(1)).convertAndSend(
                eq("DOCUMENT.BACKOUT.QUEUE"),
                eq(validJson),
                any(MessagePostProcessor.class)
        );
    }

    private TextMessage mockTextMessage(String text, String messageId, String correlationId, int deliveryCount) throws Exception {
        TextMessage msg = mock(TextMessage.class);
        when(msg.getText()).thenReturn(text);
        when(msg.getJMSMessageID()).thenReturn(messageId);
        when(msg.getJMSCorrelationID()).thenReturn(correlationId);
        when(msg.propertyExists("JMSXDeliveryCount")).thenReturn(true);
        when(msg.getIntProperty("JMSXDeliveryCount")).thenReturn(deliveryCount);
        return msg;
    }
}
