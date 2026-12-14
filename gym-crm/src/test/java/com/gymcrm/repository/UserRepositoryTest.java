package com.gymcrm.repository;

import com.gymcrm.storage.DataInitializer;
import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.TrainingType;
import com.gymcrm.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import(DataInitializer.class)
@DisplayName("UserRepository")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;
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

    private Trainee newTrainee(String username) {
        Trainee t = new Trainee();
        t.setFirstName("Alice");
        t.setLastName("Brown");
        t.setUsername(username);
        t.setPassword("testPass01");
        t.setActive(true);
        t.setDateOfBirth(LocalDate.of(1990, 1, 1));
        t.setAddress("Test Street");
        return t;
    }

    private Trainer newTrainer(String username) {
        Trainer tr = new Trainer();
        tr.setFirstName("Bob");
        tr.setLastName("Green");
        tr.setUsername(username);
        tr.setPassword("testPass02");
        tr.setActive(true);
        tr.setSpecialization(yogaType);
        return tr;
    }

    @Test
    @DisplayName("findByUsername: resolves a trainee's username to the concrete Trainee subtype")
    void findByUsername_resolvesConcreteTraineeSubtype() {
        traineeRepository.save(newTrainee("Alice.Brown"));

        Optional<User> found = userRepository.findByUsername("Alice.Brown");

        assertTrue(found.isPresent());
        assertInstanceOf(Trainee.class, found.get());
        assertEquals("Alice", found.get().getFirstName());
        assertEquals("testPass01", found.get().getPassword());
    }

    @Test
    @DisplayName("findByUsername: resolves a trainer's username to the concrete Trainer subtype")
    void findByUsername_resolvesConcreteTrainerSubtype() {
        trainerRepository.save(newTrainer("Bob.Green"));

        Optional<User> found = userRepository.findByUsername("Bob.Green");

        assertTrue(found.isPresent());
        assertInstanceOf(Trainer.class, found.get());
        assertEquals("Bob", found.get().getFirstName());
    }

    @Test
    @DisplayName("findByUsername: unknown username returns empty, regardless of role")
    void findByUsername_unknown_empty() {
        assertTrue(userRepository.findByUsername("nobody.here").isEmpty());
    }

    @Test
    @DisplayName("findByUsername: null username returns empty rather than throwing")
    void findByUsername_null_empty() {
        assertTrue(userRepository.findByUsername(null).isEmpty());
    }

    @Test
    @DisplayName("update: a password change on a trainee-backed User persists to the trainee")
    void update_traineeBackedUser_persistsPasswordChange() {
        Trainee saved = traineeRepository.save(newTrainee("Carol.King"));
        User user = userRepository.findByUsername("Carol.King").orElseThrow();

        user.setPassword("newPass999");
        userRepository.update(user);

        Trainee reloaded = traineeRepository.findById(saved.getId()).orElseThrow();
        assertEquals("newPass999", reloaded.getPassword());
    }

    @Test
    @DisplayName("update: a password change on a trainer-backed User persists to the trainer")
    void update_trainerBackedUser_persistsPasswordChange() {
        Trainer saved = trainerRepository.save(newTrainer("Dave.Adams"));
        User user = userRepository.findByUsername("Dave.Adams").orElseThrow();

        user.setPassword("anotherNewPass");
        userRepository.update(user);

        Trainer reloaded = trainerRepository.findById(saved.getId()).orElseThrow();
        assertEquals("anotherNewPass", reloaded.getPassword());
    }
}
