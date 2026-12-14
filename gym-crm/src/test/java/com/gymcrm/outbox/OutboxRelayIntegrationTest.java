package com.gymcrm.outbox;

import com.gymcrm.client.event.TrainingAddedEvent;
import com.gymcrm.client.event.TrainingsRemovedEvent;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import com.jayway.jsonpath.JsonPath;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real database + embedded broker. Proves the properties the whole outbox exists for: the row commits or rolls back
 * together with the business transaction, and what the relay puts on the wire is the row.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:gymcrm_outbox_it;DB_CLOSE_DELAY=-1;MODE=MySQL")
@DisplayName("Outbox: recorder + relay with a real database and an embedded broker")
class OutboxRelayIntegrationTest {

    @Autowired
    private OutboxEventRepository repository;
    @Autowired
    private OutboxRelay relay;
    @Autowired
    private OutboxProbe probe;
    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JmsTemplate jmsTemplate;
    @Value("${trainer-workload.jms.destination.workload-updates}")
    private String destination;

    private TransactionTemplate transaction;
    private JmsTemplate receiveTemplate;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        receiveTemplate = new JmsTemplate(jmsTemplate.getConnectionFactory());
        receiveTemplate.setReceiveTimeout(3000);
        MDC.clear();
        repository.deleteAll();
        drainQueue();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        repository.deleteAll();
        drainQueue();
    }

    private void drainQueue() {
        JmsTemplate noWait = new JmsTemplate(jmsTemplate.getConnectionFactory());
        noWait.setReceiveTimeout(50);
        while (noWait.receive(destination) != null) {
            // drain
        }
    }

    private Training training(String trainerUsername, int minutes) {
        Trainer trainer = new Trainer();
        trainer.setUsername(trainerUsername);
        trainer.setFirstName("Jane");
        trainer.setLastName("Doe");
        trainer.setActive(true);
        Training training = new Training();
        training.setTrainer(trainer);
        training.setTrainingDate(LocalDate.of(2026, 4, 15));
        training.setDurationMinutes(minutes);
        return training;
    }

    @Test
    @DisplayName("a committed event is published once, as the row says, with token, correlation id and message group")
    void committedEvent_isPublishedOnce() throws JMSException {
        MDC.put("transactionId", "txn-outbox-1");
        transaction.executeWithoutResult(status ->
                eventPublisher.publishEvent(new TrainingAddedEvent(this, training("jane.doe", 45))));
        MDC.clear();

        assertEquals(1, repository.countBySentAtIsNull(), "committed with the transaction, still pending");

        relay.relayPending();

        Message received = receiveTemplate.receive(destination);
        assertNotNull(received, "the relay must have published the row");
        assertTrue(received instanceof TextMessage);
        String json = ((TextMessage) received).getText();
        OutboxEvent row = repository.findAll().get(0);

        assertEquals("jane.doe", JsonPath.<String>read(json, "$.trainerUsername"));
        assertEquals("ADD", JsonPath.<String>read(json, "$.actionType"));
        assertEquals(45, JsonPath.<Integer>read(json, "$.trainingDuration"));
        assertEquals(row.getEventId(), JsonPath.<String>read(json, "$.eventId"),
                "the consumer de-duplicates on this id, it must be the row's");
        assertEquals(3, received.getStringProperty("serviceAuthToken").split("\\.").length);
        assertEquals("txn-outbox-1", received.getStringProperty("transactionId"));
        assertEquals("jane.doe", received.getStringProperty("JMSXGroupID"));

        assertNotNull(row.getSentAt(), "published rows are stamped");
        assertEquals(0, repository.countBySentAtIsNull());
    }

    @Test
    @DisplayName("the silent probe reports exactly the pending rows: nothing, then pending, then nothing again after publishing")
    void probe_followsThePendingRows() {
        assertTrue(!probe.hasPending());
        assertEquals(0, probe.pendingCount());

        transaction.executeWithoutResult(status ->
                eventPublisher.publishEvent(new TrainingAddedEvent(this, training("jane.doe", 45))));
        assertTrue(probe.hasPending());
        assertEquals(1, probe.pendingCount());

        relay.relayPending();
        assertTrue(!probe.hasPending());
        assertEquals(0, probe.pendingCount());
    }

    @Test
    @DisplayName("a second poll does not publish the same row again")
    void secondPoll_doesNotRepublish() {
        transaction.executeWithoutResult(status ->
                eventPublisher.publishEvent(new TrainingAddedEvent(this, training("jane.doe", 45))));

        relay.relayPending();
        assertNotNull(receiveTemplate.receive(destination));

        relay.relayPending();
        JmsTemplate shortWait = new JmsTemplate(jmsTemplate.getConnectionFactory());
        shortWait.setReceiveTimeout(300);
        assertNull(shortWait.receive(destination), "already published: nothing more may arrive");
    }

    @Test
    @DisplayName("a rolled-back transaction leaves no outbox row, so no phantom notification is ever sent")
    void rolledBackTransaction_leavesNoRow() {
        transaction.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new TrainingAddedEvent(this, training("jane.doe", 45)));
            status.setRollbackOnly();
        });

        assertEquals(0, repository.count());
        relay.relayPending();
        JmsTemplate shortWait = new JmsTemplate(jmsTemplate.getConnectionFactory());
        shortWait.setReceiveTimeout(300);
        assertNull(shortWait.receive(destination));
    }

    @Test
    @DisplayName("publishing the event outside a transaction fails loudly instead of being silently unreliable")
    void eventOutsideTransaction_isRejected() {
        assertThrows(IllegalTransactionStateException.class, () ->
                eventPublisher.publishEvent(new TrainingAddedEvent(this, training("jane.doe", 45))));
        assertEquals(0, repository.count());
    }

    @Test
    @DisplayName("removed trainings are published as DELETEs in the order they were recorded")
    void removedTrainings_arePublishedInOrder() throws JMSException {
        transaction.executeWithoutResult(status -> eventPublisher.publishEvent(new TrainingsRemovedEvent(this,
                List.of(training("first.trainer", 30), training("second.trainer", 60)))));

        relay.relayPending();

        Message one = receiveTemplate.receive(destination);
        Message two = receiveTemplate.receive(destination);
        assertNotNull(one);
        assertNotNull(two);
        assertEquals("first.trainer", JsonPath.<String>read(((TextMessage) one).getText(), "$.trainerUsername"));
        assertEquals("second.trainer", JsonPath.<String>read(((TextMessage) two).getText(), "$.trainerUsername"));
        assertEquals("DELETE", JsonPath.<String>read(((TextMessage) one).getText(), "$.actionType"));
    }
}
