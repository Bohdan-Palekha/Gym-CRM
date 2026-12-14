package com.gymcrm.outbox;

import com.gymcrm.client.TrainerWorkloadPublisher;
import com.gymcrm.client.dto.ActionType;
import com.gymcrm.client.dto.TrainerWorkloadRequest;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.data.domain.Pageable;
import org.springframework.jms.JmsException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OutboxRelay")
class OutboxRelayTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-15T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 1, 15, 10, 0);

    @Mock
    private OutboxEventRepository repository;
    @Mock
    private OutboxProbe probe;
    @Mock
    private TrainerWorkloadPublisher publisher;
    @Mock
    private PlatformTransactionManager transactionManager;

    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        //a template over a mock manager still runs the callback; commit/rollback are no-ops
        org.mockito.Mockito.lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        //most tests have pending rows: the idle case has its own test
        org.mockito.Mockito.lenient().when(probe.hasPending()).thenReturn(true);
        relay = new OutboxRelay(repository, probe, publisher, new TransactionTemplate(transactionManager), CLOCK, 2, 7);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    /**
     * Makes publishing fail for exactly ONE event. doAnswer(any()) on purpose, not doThrow(...).publish(thatEvent): under strict
     * stubs Mockito rejects a call whose argument differs from the stubbed one (PotentialStubbingProblem, a RuntimeException),
     * which the relay would rightly treat as a failed publish, wrongly failing the OTHER events of the batch too.
     */
    private void failPublishingOf(OutboxEvent failing) {
        doAnswer(invocation -> {
            TrainerWorkloadRequest sent = invocation.getArgument(0);
            if (failing.getEventId().equals(sent.eventId().toString())) {
                throw new JmsException("broker down") { };
            }
            return null;
        }).when(publisher).publish(any(TrainerWorkloadRequest.class));
    }

    private static OutboxEvent row(long id, String trainer, ActionType action, String transactionId) {
        Trainer t = new Trainer();
        t.setUsername(trainer);
        t.setFirstName("F");
        t.setLastName("L");
        t.setActive(true);
        Training training = new Training();
        training.setTrainer(t);
        training.setTrainingDate(LocalDate.of(2026, 3, 1));
        training.setDurationMinutes(60);
        OutboxEvent event = OutboxEvent.of(training, action, transactionId, NOW.minusMinutes(1));
        event.setId(id);
        return event;
    }

    @Test
    @DisplayName("publishes pending rows oldest first and stamps each as sent")
    void publishesInOrder_andStampsSent() {
        OutboxEvent first = row(1, "a.trainer", ActionType.ADD, null);
        OutboxEvent second = row(2, "a.trainer", ActionType.DELETE, null);
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(List.of(first, second), List.of());

        relay.relayPending();

        InOrder order = inOrder(publisher);
        order.verify(publisher).publish(first.toRequest());
        order.verify(publisher).publish(second.toRequest());
        assertEquals(NOW, first.getSentAt());
        assertEquals(NOW, second.getSentAt());
        assertEquals(1, first.getAttempts());
    }

    @Test
    @DisplayName("the first failure ends the batch: later rows wait, so an ADD is never overtaken by its DELETE")
    void firstFailure_stopsTheBatch_andKeepsTheRowPending() {
        OutboxEvent first = row(1, "a.trainer", ActionType.ADD, null);
        OutboxEvent second = row(2, "a.trainer", ActionType.DELETE, null);
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(List.of(first, second));
        failPublishingOf(first);

        relay.relayPending();

        verify(publisher, never()).publish(second.toRequest());
        assertNull(first.getSentAt(), "not published, so it must stay pending");
        assertEquals(1, first.getAttempts(), "the failed attempt is recorded for monitoring");
        assertNull(second.getSentAt());
        assertEquals(0, second.getAttempts());
        //one failed batch, no busy loop
        verify(repository, times(1)).findBySentAtIsNullOrderByIdAsc(any(Pageable.class));
    }

    @Test
    @DisplayName("rows published before the failure are still stamped as sent")
    void rowsBeforeTheFailure_areStamped() {
        OutboxEvent ok = row(1, "a.trainer", ActionType.ADD, null);
        OutboxEvent failing = row(2, "b.trainer", ActionType.ADD, null);
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(List.of(ok, failing));
        failPublishingOf(failing);

        relay.relayPending();

        assertNotNull(ok.getSentAt());
        assertNull(failing.getSentAt());
    }

    @Test
    @DisplayName("the correlation id of the original request is back in the MDC while its message is published")
    void restoresTransactionId_duringPublish() {
        OutboxEvent event = row(1, "a.trainer", ActionType.ADD, "txn-from-the-request");
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(List.of(event));
        List<String> seen = new ArrayList<>();
        doAnswer(invocation -> {
            seen.add(MDC.get("transactionId"));
            return null;
        }).when(publisher).publish(any(TrainerWorkloadRequest.class));

        relay.relayPending();

        assertEquals(List.of("txn-from-the-request"), seen);
        assertNull(MDC.get("transactionId"), "must not leak into the scheduler thread");
    }

    @Test
    @DisplayName("keeps draining while batches come back full, stops at the first short one")
    void drainsBacklog_whileBatchesAreFull() {
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(
                List.of(row(1, "a", ActionType.ADD, null), row(2, "a", ActionType.ADD, null)),   //full (batch size 2)
                List.of(row(3, "a", ActionType.ADD, null)));                                      //short: done

        relay.relayPending();

        verify(repository, times(2)).findBySentAtIsNullOrderByIdAsc(any(Pageable.class));
        verify(publisher, times(3)).publish(any(TrainerWorkloadRequest.class));
    }

    @Test
    @DisplayName("an idle tick is one silent probe: no transaction, no ORM query, nothing for show-sql to print")
    void idleTick_touchesNeitherTheRepositoryNorTheBroker() {
        when(probe.hasPending()).thenReturn(false);

        relay.relayPending();

        verify(repository, never()).findBySentAtIsNullOrderByIdAsc(any(Pageable.class));
        verify(publisher, never()).publish(any());
        verify(transactionManager, never()).getTransaction(any());
    }

    @Test
    @DisplayName("an empty outbox publishes nothing")
    void emptyOutbox_isANoOp() {
        when(repository.findBySentAtIsNullOrderByIdAsc(any(Pageable.class))).thenReturn(List.of());

        relay.relayPending();

        verify(publisher, never()).publish(any());
    }

    @Test
    @DisplayName("purge removes published rows older than the retention period, never pending ones")
    void purge_usesTheRetentionCutoff() {
        when(repository.deleteSentBefore(any(LocalDateTime.class))).thenReturn(3);

        relay.purgePublished();

        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteSentBefore(cutoff.capture());
        assertEquals(NOW.minusDays(7), cutoff.getValue());
    }
}
