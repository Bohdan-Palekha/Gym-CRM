package com.gymcrm.repository;

import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import com.gymcrm.model.TrainingType;
import com.gymcrm.storage.DataInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The H2-based tests let hibernate generate the schema, so they cannot notice a drift between the entities and the
 * Flyway migrations that dev/stg/prod actually run. This one can: it applies db/migration to a real MySQL 8 and boots
 * hibernate with ddl-auto=validate. An entity change without a matching migration, a wrong column type or a missing
 * table fails the context start here instead of the first deployment.
 * <p>
 * Skipped (not failed) when no Docker daemon is available.
 */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DataInitializer.class)
@DisplayName("Flyway migrations against a real MySQL")
class MySqlMigrationIntegrationTest {

    @Container
    @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4"); //Testcontainers 2: own package, no generics

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TraineeRepository traineeRepository;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private TrainingRepository trainingRepository;
    @Autowired
    private TrainingTypeRepository trainingTypeRepository;

    @Test
    @DisplayName("every migration applied successfully and hibernate validated the entities against the result")
    void migrationsApplied_andSchemaMatchesEntities() {
        //reaching this line already proves ddl-auto=validate accepted the migrated schema
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Integer.class);
        assertTrue(applied != null && applied >= 1, "at least the V1 baseline must be recorded");
    }

    @Test
    @DisplayName("the training type catalog is seeded and every enum constant fits the native ENUM column")
    void catalogSeeded() {
        assertEquals(TrainingType.TrainingTypeName.values().length, trainingTypeRepository.count());
    }

    @Test
    @DisplayName("round trip: JOINED inheritance, many-to-many, criteria specification and NOT EXISTS query on MySQL")
    void roundTrip_throughRealQueries() {
        TrainingType yoga = trainingTypeRepository.findByName(TrainingType.TrainingTypeName.YOGA).orElseThrow();

        Trainer trainer = new Trainer();
        trainer.setFirstName("Marcus");
        trainer.setLastName("Trainer");
        trainer.setUsername("Marcus.Trainer");
        trainer.setPassword("x");
        trainer.setActive(true);
        trainer.setSpecialization(yoga);
        trainer = trainerRepository.save(trainer);

        Trainer other = new Trainer();
        other.setFirstName("Olga");
        other.setLastName("Other");
        other.setUsername("Olga.Other");
        other.setPassword("x");
        other.setActive(true);
        other.setSpecialization(yoga);
        trainerRepository.save(other);

        Trainee trainee = new Trainee();
        trainee.setFirstName("Alice");
        trainee.setLastName("Owner");
        trainee.setUsername("Alice.Owner");
        trainee.setPassword("x");
        trainee.setActive(true);
        trainee = traineeRepository.save(trainee);
        traineeRepository.updateTrainers("Alice.Owner", List.of(trainer));

        Training training = new Training();
        training.setTrainee(trainee);
        training.setTrainer(trainer);
        training.setTrainingName("Morning Yoga");
        training.setTrainingType(yoga);
        training.setTrainingDate(LocalDate.of(2030, 1, 15));
        training.setDurationMinutes(60);
        trainingRepository.save(training);

        //specification: owner + date range + partial, case-insensitive trainer name + type
        List<Training> found = trainingRepository.findByTraineeCriteria("Alice.Owner",
                LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 31), "MARC", TrainingType.TrainingTypeName.YOGA);
        assertEquals(1, found.size());
        assertEquals(0, trainingRepository.findByTraineeCriteria("Alice.Owner", null, null, "nobody", null).size());
        assertEquals(1, trainingRepository.findByTrainerCriteria("Marcus.Trainer", null, null, "alice").size());

        //the NOT EXISTS query: Olga is not assigned to Alice, Marcus is
        List<Trainer> unassigned = trainerRepository.findActiveNotAssignedToTrainee("Alice.Owner");
        assertEquals(List.of("Olga.Other"), unassigned.stream().map(Trainer::getUsername).toList());

        assertEquals(1, trainingRepository.deleteByTraineeId(trainee.getId()));
    }
}
