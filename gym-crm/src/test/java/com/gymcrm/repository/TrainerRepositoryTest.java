package com.gymcrm.repository;

import com.gymcrm.storage.DataInitializer;
import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.TrainingType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import(DataInitializer.class)
@DisplayName("TrainerRepository")
class TrainerRepositoryTest {

    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private TraineeRepository traineeRepository;
    @Autowired
    private EntityManager em;

    private TrainingType yogaType;
    private TrainingType fitnessType;

    @BeforeEach
    void loadReferenceData() {
        yogaType = fetchType(TrainingType.TrainingTypeName.YOGA);
        fitnessType = fetchType(TrainingType.TrainingTypeName.FITNESS);
    }

    private TrainingType fetchType(TrainingType.TrainingTypeName name) {
        return em
                .createQuery("SELECT t FROM TrainingType t WHERE t.trainingTypeName = :n", TrainingType.class)
                .setParameter("n", name).getSingleResult();
    }

    private Trainer newTrainer(String firstName, String lastName, String username,
                               TrainingType type, boolean active) {
        Trainer tr = new Trainer();
        tr.setFirstName(firstName);
        tr.setLastName(lastName);
        tr.setUsername(username);
        tr.setPassword("p");
        tr.setActive(active);
        tr.setSpecialization(type);
        return tr;
    }

    private Trainee newTrainee(String username) {
        Trainee te = new Trainee();
        te.setFirstName("T");
        te.setLastName("E");
        te.setUsername(username);
        te.setPassword("p");
        te.setActive(true);
        return te;
    }

    @Test
    @DisplayName("save: inserts into users + trainer tables; id assigned")
    void save_persistsBothTables() {
        Trainer saved = trainerRepository.save(newTrainer("John", "Doe", "John.Doe", yogaType, true));

        assertNotNull(saved.getId());
        assertEquals(saved.getId(), saved.getUserId()); // JOINED: id = user_id
        assertEquals(TrainingType.TrainingTypeName.YOGA,
                saved.getSpecialization().getTrainingTypeName());
    }

    @Test
    @DisplayName("findByUsername: inherited username column is queried directly")
    void findByUsername_returnsTrainer() {
        trainerRepository.save(newTrainer("Jane", "Doe", "Jane.Doe", fitnessType, true));

        Optional<Trainer> found = trainerRepository.findByUsername("Jane.Doe");

        assertTrue(found.isPresent());
        assertEquals("Jane", found.get().getFirstName());
        assertEquals("Jane.Doe", found.get().getUsername());
    }

    @Test
    @DisplayName("findByUsername: unknown username returns empty")
    void findByUsername_unknown_empty() {
        assertTrue(trainerRepository.findByUsername("no.one").isEmpty());
    }

    @Test
    @DisplayName("findAll: returns all saved trainers")
    void findAll_returnsAll() {
        trainerRepository.save(newTrainer("A", "1", "A.1", yogaType, true));
        trainerRepository.save(newTrainer("B", "2", "B.2", fitnessType, true));
        assertTrue(trainerRepository.findAll().size() >= 2);
    }

    @Test
    @DisplayName("update: persists changes to both users and trainer tables")
    void update_persistsChanges() {
        Trainer saved = trainerRepository.save(newTrainer("Old", "Name", "Old.Name", yogaType, true));
        saved.setFirstName("Updated");
        Trainer updated = trainerRepository.update(saved);
        assertEquals("Updated", updated.getFirstName());
    }


    @Test
    @DisplayName("Task 17: excludes trainers already assigned to the trainee")
    void findActiveNotAssigned_excludesAssigned() {
        Trainer t1 = trainerRepository.save(newTrainer("Ana", "T", "Ana.T", yogaType, true));
        Trainer t2 = trainerRepository.save(newTrainer("Ben", "U", "Ben.U", fitnessType, true));
        Trainee trainee = traineeRepository.save(newTrainee("trainee.one"));
        traineeRepository.updateTrainers(trainee.getUsername(), List.of(t1));

        List<Trainer> result = trainerRepository.findActiveNotAssignedToTrainee(trainee.getUsername());

        assertFalse(result.contains(t1));
        assertTrue(result.contains(t2));
    }

    @Test
    @DisplayName("Task 17: excludes inactive trainers (tr.active = true in HQL)")
    void findActiveNotAssigned_excludesInactive() {
        Trainer active = trainerRepository.save(newTrainer("Cara", "V", "Cara.V", yogaType, true));
        Trainer inactive = trainerRepository.save(newTrainer("Dan", "W", "Dan.W", fitnessType, false));
        Trainee trainee = traineeRepository.save(newTrainee("trainee.two"));

        List<Trainer> result = trainerRepository.findActiveNotAssignedToTrainee(trainee.getUsername());

        assertTrue(result.contains(active));
        assertFalse(result.contains(inactive));
    }

    @Test
    @DisplayName("Task 17: trainee with no assignments gets all active trainers")
    void findActiveNotAssigned_noAssignments_returnsAllActive() {
        trainerRepository.save(newTrainer("Eli", "X", "Eli.X", yogaType, true));
        trainerRepository.save(newTrainer("Faye", "Y", "Faye.Y", fitnessType, true));
        Trainee trainee = traineeRepository.save(newTrainee("trainee.three"));

        assertTrue(trainerRepository.findActiveNotAssignedToTrainee(trainee.getUsername()).size() >= 2);
    }
}
