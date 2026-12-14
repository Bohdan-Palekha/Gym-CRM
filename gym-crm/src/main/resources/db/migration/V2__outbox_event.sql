-- Transactional outbox for the workload notifications sent to trainer-workload-service.
-- A row is written in the SAME transaction as the training change (outbox.OutboxRecorder); outbox.OutboxRelay
-- publishes unsent rows to the broker and stamps sent_at. The notification can therefore never be lost between the
-- database commit and the broker (the old after-commit + swallow-the-exception path could).
CREATE TABLE outbox_event (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    -- travels in the message so the consumer can de-duplicate redeliveries
    event_id           VARCHAR(36)  NOT NULL,
    trainer_username   VARCHAR(255) NOT NULL,
    trainer_first_name VARCHAR(255) NOT NULL,
    trainer_last_name  VARCHAR(255) NOT NULL,
    trainer_active     BIT          NOT NULL,
    training_date      DATE         NOT NULL,
    duration_minutes   INT          NOT NULL,
    -- ADD | DELETE (client.dto.ActionType)
    action_type        VARCHAR(16)  NOT NULL,
    -- correlation id of the request that caused the event, restored into the MDC while publishing
    transaction_id     VARCHAR(100),
    created_at         DATETIME(6)  NOT NULL,
    -- NULL = still to be published
    sent_at            DATETIME(6),
    attempts           INT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_outbox_event_id UNIQUE (event_id),
    -- the relay's "oldest unsent first" scan
    INDEX idx_outbox_pending (sent_at, id)
);
