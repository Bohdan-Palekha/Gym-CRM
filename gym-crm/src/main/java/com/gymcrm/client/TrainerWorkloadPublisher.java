package com.gymcrm.client;

import com.gymcrm.client.dto.TrainerWorkloadRequest;
import com.gymcrm.client.security.InterServiceTokenProvider;
import com.gymcrm.client.security.ServiceAuthTokenMessagePostProcessor;
import com.gymcrm.client.security.TransactionIdMessagePostProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.JmsException;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes one workload notification to trainer-workload-service over ActiveMQ (queue: point to point, so with several
 * workload instances each message lands on exactly one of them).
 * <p>
 * Every message carries a freshly minted service JWT and the originating request's transaction id as JMS properties,
 * plus the trainer's username as the JMS message group.
 * <p>
 * It never swallows a failure: {@link com.gymcrm.outbox.OutboxRelay} is the only caller, and it needs the exception to
 * keep the row and retry. (Swallowing it here is how the former fire-and-forget notifier lost updates.)
 */
@Slf4j
@Component
public class TrainerWorkloadPublisher {

    /**
     * JMS-standard message group. ActiveMQ hands every message of one group to a single consumer, in order, so two
     * listener threads (or two workload instances) never process the same trainer's ADD and DELETE concurrently or out
     * of order.
     */
    public static final String MESSAGE_GROUP_PROPERTY = "JMSXGroupID";

    private final JmsTemplate jmsTemplate;
    private final String destination;
    private final ServiceAuthTokenMessagePostProcessor authTokenPostProcessor;
    private final TransactionIdMessagePostProcessor transactionIdPostProcessor;

    public TrainerWorkloadPublisher(
            JmsTemplate jmsTemplate,
            InterServiceTokenProvider tokenProvider,
            @Value("${trainer-workload.jms.destination.workload-updates:trainer-workload.updates}")
            String destination) {
        this.jmsTemplate = jmsTemplate;
        this.destination = destination;
        this.authTokenPostProcessor = new ServiceAuthTokenMessagePostProcessor(tokenProvider);
        this.transactionIdPostProcessor = new TransactionIdMessagePostProcessor();
    }

    /** @throws JmsException when the broker cannot be reached or the send fails */
    public void publish(TrainerWorkloadRequest request) {
        jmsTemplate.convertAndSend(destination, request, message -> {
            message.setStringProperty(MESSAGE_GROUP_PROPERTY, request.trainerUsername());
            return transactionIdPostProcessor.postProcessMessage(authTokenPostProcessor.postProcessMessage(message));
        });
        log.debug("Published workload event {} (trainer={}, action={}) to '{}'",
                request.eventId(), request.trainerUsername(), request.actionType(), destination);
    }
}
