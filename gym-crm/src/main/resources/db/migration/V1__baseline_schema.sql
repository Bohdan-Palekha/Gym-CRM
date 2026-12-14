-- Baseline schema, equivalent to what hibernate generated from the entities in com.gymcrm.model
-- (hbm2ddl=update in dev, a hand-provisioned schema in stg/prod). MySQL 8 / InnoDB.
--
-- Rules for later migrations: never edit an applied version, add V2__..., V3__... instead.
-- Hibernate runs with ddl-auto=validate in every Flyway-managed profile, so an entity change without a matching
-- migration fails startup (and MySqlMigrationIntegrationTest) instead of surfacing in production.

-- JOINED inheritance root of trainee and trainer (model.User)
CREATE TABLE users (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    first_name VARCHAR(255) NOT NULL,
    last_name  VARCHAR(255) NOT NULL,
    username   VARCHAR(255) NOT NULL,
    password   VARCHAR(255) NOT NULL,
    is_active  BIT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username)
);

-- reference data; rows are seeded from the TrainingTypeName enum by storage.DataInitializer
-- (hibernate 6.2+ maps @Enumerated(STRING) to a native enum column on MySQL)
CREATE TABLE training_type (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    training_type_name ENUM ('FITNESS', 'YOGA', 'ZUMBA', 'STRETCHING', 'RESISTANCE') NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_training_type_name UNIQUE (training_type_name)
);

CREATE TABLE trainee (
    user_id       BIGINT NOT NULL,
    date_of_birth DATE,
    address       VARCHAR(255),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_trainee_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE trainer (
    user_id           BIGINT NOT NULL,
    specialization_id BIGINT NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_trainer_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_trainer_specialization FOREIGN KEY (specialization_id) REFERENCES training_type (id)
);

-- Trainee.trainers (many-to-many)
CREATE TABLE trainee_trainer (
    trainee_id BIGINT NOT NULL,
    trainer_id BIGINT NOT NULL,
    PRIMARY KEY (trainee_id, trainer_id),
    CONSTRAINT fk_trainee_trainer_trainee FOREIGN KEY (trainee_id) REFERENCES trainee (user_id),
    CONSTRAINT fk_trainee_trainer_trainer FOREIGN KEY (trainer_id) REFERENCES trainer (user_id)
);

CREATE TABLE training (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    trainee_id       BIGINT       NOT NULL,
    trainer_id       BIGINT       NOT NULL,
    training_name    VARCHAR(255) NOT NULL,
    training_type_id BIGINT       NOT NULL,
    training_date    DATE         NOT NULL,
    duration_minutes INT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_training_trainee FOREIGN KEY (trainee_id) REFERENCES trainee (user_id),
    CONSTRAINT fk_training_trainer FOREIGN KEY (trainer_id) REFERENCES trainer (user_id),
    CONSTRAINT fk_training_type FOREIGN KEY (training_type_id) REFERENCES training_type (id),
    -- the two list screens filter by owner and date range (TrainingSpecifications); the leading column also serves
    -- the foreign key and "all trainings of X" lookups
    INDEX idx_training_trainee_date (trainee_id, training_date),
    INDEX idx_training_trainer_date (trainer_id, training_date)
);

-- InnoDB creates the trainer_id index of the join table implicitly for its foreign key
