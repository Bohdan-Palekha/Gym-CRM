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

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import(DataInitializer.class)
@DisplayName("TraineeRepository")
class TraineeRepositoryTest {

    @Autowired
    private TraineeRepository traineeRepository;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private EntityManager em;

    private TrainingType yogaType;

    @BeforeEach
    void loadReferenceData() {
        yogaType = em
                .createQuery("SELECT t FROM TrainingType t WHERE t.trainingTypeName = :n", TrainingType.class)
                .setParameter("n", TrainingType.TrainingTypeName.YOGA)
                .getSingleResult();
    }


    private Trainee newTrainee(String firstName, String lastName, String username) {
        Trainee t = new Trainee();
        t.setFirstName(firstName);
        t.setLastName(lastName);
        t.setUsername(username);
        t.setPassword("testPass01");
        t.setActive(true);
        t.setDateOfBirth(LocalDate.of(1990, 1, 1));
        t.setAddress("Test Street");
        return t;
    }

    private Trainer newTrainer(String username) {
        Trainer tr = new Trainer();
        tr.setFirstName("T");
        tr.setLastName("R");
        tr.setUsername(username);
        tr.setPassword("p");
        tr.setActive(true);
        tr.setSpecialization(yogaType);
        return tr;
    }

    @Test
    @DisplayName("save: persists into both users and trainee tables; id assigned")
    void save_persistsBothTables() {
        Trainee saved = traineeRepository.save(newTrainee("Alice", "Brown", "Alice.Brown"));

        assertNotNull(saved.getId());
        // getUserId() now returns getId() — same value (JOINED inheritance)
        assertEquals(saved.getId(), saved.getUserId());
        assertEquals("Alice.Brown", saved.getUsername());
        assertEquals("Alice", saved.getFirstName());
    }

    @Test
    @DisplayName("findById: loads inherited User fields alongside Trainee fields")
    void findById_loadsInheritedFields() {
        Trainee saved = traineeRepository.save(newTrainee("Bob", "Green", "Bob.Green"));

        Optional<Trainee> found = traineeRepository.findById(saved.getId());

        assertTrue(found.isPresent());
        assertEquals("Bob.Green", found.get().getUsername());
        assertEquals("Bob", found.get().getFirstName());
        assertTrue(found.get().isActive());
    }

    @Test
    @DisplayName("findById: returns empty Optional for non-existing id")
    void findById_nonExisting_empty() {
        assertTrue(traineeRepository.findById(999_999L).isEmpty());
    }

    @Test
    @DisplayName("findByUsername: queries inherited username column")
    void findByUsername_returnsTrainee() {
        traineeRepository.save(newTrainee("Carol", "King", "Carol.King"));

        Optional<Trainee> found = traineeRepository.findByUsername("Carol.King");

        assertTrue(found.isPresent());
        assertEquals("Carol", found.get().getFirstName());
    }

    @Test
    @DisplayName("findByUsername: unknown username returns empty")
    void findByUsername_unknown_empty() {
        assertTrue(traineeRepository.findByUsername("nobody.here").isEmpty());
    }

    @Test
    @DisplayName("findAll: returns all persisted trainees with inherited fields")
    void findAll_returnsAll() {
        traineeRepository.save(newTrainee("Dave", "A", "Dave.A"));
        traineeRepository.save(newTrainee("Eve", "B", "Eve.B"));

        List<Trainee> all = traineeRepository.findAll();
        assertTrue(all.size() >= 2);
        assertTrue(all.stream().allMatch(t -> t.getFirstName() != null));
    }

    @Test
    @DisplayName("update: persists changes to both users and trainee tables")
    void update_persistsChanges() {
        Trainee saved = traineeRepository.save(newTrainee("Frank", "Z", "Frank.Z"));
        saved.setAddress("New Address 99");
        saved.setFirstName("Franklin");     // inherited User field

        traineeRepository.update(saved);

        Trainee reloaded = traineeRepository.findById(saved.getId()).orElseThrow();
        assertEquals("New Address 99", reloaded.getAddress());
        assertEquals("Franklin", reloaded.getFirstName());
    }

    @Test
    @DisplayName("deleteById: removes rows from both users and trainee tables")
    void deleteById_removesBothRows() {
        Trainee saved = traineeRepository.save(newTrainee("Grace", "H", "Grace.H"));
        traineeRepository.deleteById(saved.getId());
        assertTrue(traineeRepository.findById(saved.getId()).isEmpty());
    }

    @Test
    @DisplayName("deleteByUsername: removes rows from both tables")
    void deleteByUsername_removesBothRows() {
        traineeRepository.save(newTrainee("Hank", "I", "Hank.I"));
        traineeRepository.deleteByUsername("Hank.I");
        assertTrue(traineeRepository.findByUsername("Hank.I").isEmpty());
    }

    @Test
    @DisplayName("updateTrainers: replaces trainer set in trainee_trainer join table")
    void updateTrainers_replacesSet() {
        Trainee trainee = traineeRepository.save(newTrainee("Ivy", "J", "Ivy.J"));
        Trainer trainer = trainerRepository.save(newTrainer("Trainer.One"));

        Trainee updated = traineeRepository.updateTrainers("Ivy.J", List.of(trainer));

        assertEquals(1, updated.getTrainers().size());
        assertTrue(updated.getTrainers().contains(trainer));
    }

    @Test
    @DisplayName("updateTrainers: empty list clears join table for trainee")
    void updateTrainers_emptyList_clearsJoinTable() {
        traineeRepository.save(newTrainee("Jack", "K", "Jack.K"));
        assertTrue(traineeRepository.updateTrainers("Jack.K", List.of()).getTrainers().isEmpty());
    }
}
