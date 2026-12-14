package com.gymcrm.client;

import com.gymcrm.client.dto.ActionType;
import com.gymcrm.client.dto.TrainerWorkloadRequest;
import com.gymcrm.client.security.InterServiceTokenProvider;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.jms.JmsException;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TrainerWorkloadPublisher (JMS)")
class TrainerWorkloadPublisherTest {

    private static final String DESTINATION = "trainer-workload.updates.test";

    @Mock
    private JmsTemplate jmsTemplate;
    @Mock
    private InterServiceTokenProvider tokenProvider;

    private TrainerWorkloadPublisher publisher;

    private final TrainerWorkloadRequest request = new TrainerWorkloadRequest("john.smith", "John", "Smith", true,
            LocalDate.of(2026, 3, 1), 60, ActionType.ADD, UUID.fromString("11111111-2222-3333-4444-555555555555"));

    @BeforeEach
    void setUp() {
        publisher = new TrainerWorkloadPublisher(jmsTemplate, tokenProvider, DESTINATION);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("sends the request, event id included, to the configured destination")
    void publish_sendsTheRequestToTheDestination() {
        publisher.publish(request);

        ArgumentCaptor<TrainerWorkloadRequest> captor = ArgumentCaptor.forClass(TrainerWorkloadRequest.class);
        verify(jmsTemplate).convertAndSend(eq(DESTINATION), captor.capture(), any(MessagePostProcessor.class));
        assertEquals(request, captor.getValue());
        assertEquals(UUID.fromString("11111111-2222-3333-4444-555555555555"), captor.getValue().eventId());
        verifyNoMoreInteractions(jmsTemplate);
    }

    @Test
    @DisplayName("the message carries a fresh service token, the MDC transaction id and the trainer as JMS message group")
    void publish_enrichesTheMessage() throws JMSException {
        when(tokenProvider.generateToken()).thenReturn("signed-jwt");
        MDC.put("transactionId", "txn-42");
        Message jmsMessage = mock(Message.class);

        publisher.publish(request);

        ArgumentCaptor<MessagePostProcessor> postProcessor = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(jmsTemplate).convertAndSend(eq(DESTINATION), any(TrainerWorkloadRequest.class), postProcessor.capture());
        postProcessor.getValue().postProcessMessage(jmsMessage);

        verify(jmsMessage).setStringProperty("serviceAuthToken", "signed-jwt");
        verify(jmsMessage).setStringProperty("transactionId", "txn-42");
        verify(jmsMessage).setStringProperty("JMSXGroupID", "john.smith");
    }

    @Test
    @DisplayName("a broker failure propagates: the outbox relay needs it to keep the row and retry")
    void publish_whenBrokerUnreachable_propagates() {
        doThrow(new JmsException("broker unreachable") { })
                .when(jmsTemplate)
                .convertAndSend(eq(DESTINATION), any(TrainerWorkloadRequest.class), any(MessagePostProcessor.class));

        assertThrows(JmsException.class, () -> publisher.publish(request));
    }
}
