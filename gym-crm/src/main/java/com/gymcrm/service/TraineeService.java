package com.gymcrm.service;

import com.gymcrm.client.event.TrainingsRemovedEvent;
import com.gymcrm.repository.TraineeRepository;
import com.gymcrm.repository.TrainerRepository;
import com.gymcrm.repository.TrainingRepository;
import com.gymcrm.exception.EntityNotFoundException;
import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import com.gymcrm.model.TrainingType;
import com.gymcrm.metrics.GymMetrics;
import com.gymcrm.util.PasswordGenerator;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
public class TraineeService {

    private TraineeRepository traineeRepository;
    private TrainerRepository trainerRepository;
    private TrainingRepository trainingRepository;
    private PasswordGenerator passwordGenerator;
    private UsernameService usernameService;
    private GymMetrics gymMetrics;
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    public void setTraineeRepository(TraineeRepository d) {
        this.traineeRepository = d;
    }

    @Autowired
    public void setTrainerRepository(TrainerRepository d) {
        this.trainerRepository = d;
    }

    @Autowired
    public void setTrainingRepository(TrainingRepository d) {
        this.trainingRepository = d;
    }

    @Autowired
    public void setPasswordGenerator(PasswordGenerator g) {
        this.passwordGenerator = g;
    }

    @Autowired
    public void setUsernameService(UsernameService s) {
        this.usernameService = s;
    }

    @Autowired
    public void setGymMetrics(GymMetrics m) {
        this.gymMetrics = m;
    }

    //microservices task 4
    //TrainingsRemovedEvent is recorded as outbox rows by outbox.OutboxRecorder inside THIS transaction, then published by
    //outbox.OutboxRelay
    //thus cascade delete training are reported to workload service.
    @Autowired
    public void setEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    private PasswordEncoder passwordEncoder;

    @Autowired
    public void setPasswordEncoder(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    //task2
    //hash is persisted
    //plaintext is in rawPassword field of returned entity for the response
    @Transactional
    public Trainee createTrainee(String firstName, String lastName,
                                 LocalDate dateOfBirth, String address) {
        usernameService.validateName(firstName, "firstName");
        usernameService.validateName(lastName, "lastName");

        String rawPassword = passwordGenerator.generate();

        Trainee trainee = new Trainee();
        trainee.setFirstName(firstName);
        trainee.setLastName(lastName);
        trainee.setUsername(usernameService.reserveUsername(firstName, lastName));
        trainee.setPassword(passwordEncoder.encode(rawPassword));
        trainee.setActive(true);
        trainee.setDateOfBirth(dateOfBirth);
        trainee.setAddress(address);

        Trainee saved = traineeRepository.save(trainee);
        saved.setRawPassword(rawPassword);
        log.info("Created trainee username={}", saved.getUsername());
        gymMetrics.incrementTraineeRegistrations();
        return saved;
    }

    //task6
    @Transactional(readOnly = true)
    public Optional<Trainee> selectTraineeByUsername(String username) {
        return traineeRepository.findByUsername(username);
    }

    @Transactional(readOnly = true)
    public Optional<Trainee> selectTrainee(Long id) {
        return traineeRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<Trainee> selectAllTrainees() {
        return traineeRepository.findAll();
    }

    //REST task 5 same lookup as selectTraineeByUsername, but also eager initialization
    //for lazy trainers collection while session is open,
    //thus controller can safely read it after this transactional method has returned
    //(collection is in memory, not not-yet-loaded proxy)
    @Transactional(readOnly = true)
    public Optional<Trainee> selectTraineeProfileByUsername(String username) {
        Optional<Trainee> found = traineeRepository.findByUsername(username);
        found.ifPresent(t -> Hibernate.initialize(t.getTrainers()));
        return found;
    }

    //task10
    @Transactional
    public Trainee updateTrainee(Trainee trainee) {
        traineeRepository.findById(trainee.getId()).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot update — trainee not found: id=" + trainee.getId()));
        Trainee updated = traineeRepository.update(trainee);
        log.info("Updated trainee id={}", updated.getId());
        return updated;
    }

    //collection completely untouched, and dirty checking persists just the changed columns.
    //to prevent data wipe of assigned trainers when profile is updated, we mutate profile
    //instead of creating transient and merging
    @Transactional
    public Trainee updateTraineeProfile(String username, String firstName, String lastName,
                                         LocalDate dateOfBirth, String address, boolean isActive) {
        usernameService.validateName(firstName, "firstName");
        usernameService.validateName(lastName, "lastName");
        //fetch the existing entity directly from the Database
        Trainee t = traineeRepository.findByUsername(username).orElseThrow(() ->
                new EntityNotFoundException("Trainee not found: " + username));
        //only change this fields
        t.setFirstName(firstName);
        t.setLastName(lastName);
        t.setDateOfBirth(dateOfBirth);
        t.setAddress(address);
        t.setActive(isActive);
        Trainee updated = traineeRepository.update(t);
        Hibernate.initialize(updated.getTrainers());
        log.info("Updated trainee profile username={}", username);
        return updated;
    }

    //task11
    @Transactional
    public Trainee activateDeactivate(String username, boolean isActive) {
        Trainee t = traineeRepository.findByUsername(username).orElseThrow(() ->
                new EntityNotFoundException("Trainee not found: " + username));
        UserActivationRule.apply(t, isActive);
        Trainee updated = traineeRepository.update(t);
        log.info("Trainee username={} isActive set to {}", username, isActive);
        return updated;
    }

    //task12
    //all training are collected for workload service before deletion
    @Transactional
    public void deleteTrainee(Long id) {
        List<Training> trainings = trainingRepository.findByTraineeId(id);
        traineeRepository.deleteById(id);
        if (!trainings.isEmpty()) {
            eventPublisher.publishEvent(new TrainingsRemovedEvent(this, trainings));
        }
        log.info("Deleted trainee id={} (cascade: {} training(s) removed)", id, trainings.size());
    }

    @Transactional
    public void deleteTraineeByUsername(String username) {
        List<Training> trainings = trainingRepository.findByTraineeCriteria(username, null, null, null, null);
        traineeRepository.deleteByUsername(username);
        if (!trainings.isEmpty()) {
            eventPublisher.publishEvent(new TrainingsRemovedEvent(this, trainings));
        }
        log.info("Deleted trainee username={} (cascade: {} training(s) removed)", username, trainings.size());
    }

    //task14
    @Transactional(readOnly = true)
    public List<Training> getTraineeTrainings(String username,
                                              LocalDate from, LocalDate to,
                                              String trainerName,
                                              TrainingType.TrainingTypeName trainingType) {
        return trainingRepository.findByTraineeCriteria(username, from, to, trainerName, trainingType);
    }

    //task15

    @Transactional(readOnly = true)
    public List<Trainer> getNotAssignedActiveTrainers(String traineeUsername) {
        return trainerRepository.findActiveNotAssignedToTrainee(traineeUsername);
    }

    //task18

    @Transactional
    public Trainee updateTraineeTrainers(String traineeUsername, List<String> trainerUsernames) {
        List<Trainer> trainers = trainerUsernames.stream()
                .map(u -> trainerRepository.findByUsername(u).orElseThrow(() ->
                        new EntityNotFoundException("Trainer not found: username=" + u)))
                .toList();
        Trainee updated = traineeRepository.updateTrainers(traineeUsername, trainers);
        log.info("Updated trainer list for trainee username={}: {} trainer(s)",
                traineeUsername, trainers.size());
        return updated;
    }
}
