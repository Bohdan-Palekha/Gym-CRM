package com.gymcrm.service;

import com.gymcrm.client.event.TrainingAddedEvent;
import com.gymcrm.repository.TraineeRepository;
import com.gymcrm.repository.TrainerRepository;
import com.gymcrm.repository.TrainingRepository;
import com.gymcrm.repository.TrainingTypeRepository;
import com.gymcrm.exception.EntityNotFoundException;
import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import com.gymcrm.model.TrainingType;
import io.micrometer.core.annotation.Timed;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

//cascade deletes handled by JPA
@Slf4j
@Service
public class TrainingService {


    private TrainingRepository trainingRepository;
    private TraineeRepository traineeRepository;
    private TrainerRepository trainerRepository;
    private TrainingTypeRepository trainingTypeRepository;
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    public void setTrainingRepository(TrainingRepository d) {
        this.trainingRepository = d;
    }

    @Autowired
    public void setTraineeRepository(TraineeRepository d) {
        this.traineeRepository = d;
    }

    @Autowired
    public void setTrainerRepository(TrainerRepository d) {
        this.trainerRepository = d;
    }

    @Autowired
    public void setTrainingTypeRepository(TrainingTypeRepository d) {
        this.trainingTypeRepository = d;
    }

    //microservices task 4
    //TrainingAddedEvent is recorded as an outbox row by outbox.OutboxRecorder inside THIS transaction (so it is committed or
    //rolled back with the training), then published to the workload service by outbox.OutboxRelay
    @Autowired
    public void setEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    //task16
    @Transactional
    public Training addTraining(String traineeUsername,
                                String trainerUsername,
                                String trainingName,
                                LocalDate trainingDate,
                                TrainingType.TrainingTypeName trainingTypeName,
                                int durationMinutes) {

        if (trainingName == null || trainingName.isBlank()) {
            throw new IllegalArgumentException("trainingName must not be blank");
        }
        if (trainingDate == null) {
            throw new IllegalArgumentException("trainingDate must not be null");
        }
        if (durationMinutes <= 0) {
            throw new IllegalArgumentException("durationMinutes must be positive");
        }
        if (trainingTypeName == null) {
            throw new IllegalArgumentException("trainingTypeName must not be null");
        }

        Trainee trainee = traineeRepository.findByUsername(traineeUsername).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot create training — trainee not found: " + traineeUsername));
        Trainer trainer = trainerRepository.findByUsername(trainerUsername).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot create training — trainer not found: " + trainerUsername));
        TrainingType type = trainingTypeRepository.findByName(trainingTypeName).orElseThrow(() ->
                new EntityNotFoundException("TrainingType not found: " + trainingTypeName));

        Training training = new Training();
        training.setTrainee(trainee);
        training.setTrainer(trainer);
        training.setTrainingName(trainingName);
        training.setTrainingDate(trainingDate);
        training.setTrainingType(type);
        training.setDurationMinutes(durationMinutes);

        Training saved = trainingRepository.save(training);
        eventPublisher.publishEvent(new TrainingAddedEvent(this, saved));
        log.info("Created training name={} trainee={} trainer={}",
                trainingName, traineeUsername, trainerUsername);
        return saved;
    }

    //REST task 14
    //no training type in request, trainers only train in their spec
    //type is derived from trainer, delegated to another addTraining
    @Timed(value = "gym.training.creation", description = "Time to create a training session via the REST API")
    @Transactional
    public Training addTraining(String traineeUsername, String trainerUsername,
                                String trainingName, LocalDate trainingDate,
                                int durationMinutes) {
        Trainer trainer = trainerRepository.findByUsername(trainerUsername).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot create training — trainer not found: " + trainerUsername));
        return addTraining(traineeUsername, trainerUsername, trainingName, trainingDate,
                trainer.getSpecialization().getTrainingTypeName(), durationMinutes);
    }

    //OLD
    @Transactional
    public Training createTraining(Long traineeId, Long trainerId,
                                   String trainingName, TrainingType trainingType,
                                   LocalDate trainingDate, int durationMinutes) {

        Trainee trainee = traineeRepository.findById(traineeId).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot create training — trainee not found: id=" + traineeId));
        Trainer trainer = trainerRepository.findById(trainerId).orElseThrow(() ->
                new EntityNotFoundException(
                        "Cannot create training — trainer not found: id=" + trainerId));

        Training training = new Training();
        training.setTrainee(trainee);
        training.setTrainer(trainer);
        training.setTrainingName(trainingName);
        training.setTrainingType(trainingType);
        training.setTrainingDate(trainingDate);
        training.setDurationMinutes(durationMinutes);

        Training saved = trainingRepository.save(training);
        eventPublisher.publishEvent(new TrainingAddedEvent(this, saved));
        log.info("Created training name={} traineeId={} trainerId={}",
                trainingName, traineeId, trainerId);
        return saved;
    }

    //read

    @Transactional(readOnly = true)
    public Optional<Training> selectTraining(Long id) {
        return trainingRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<Training> selectAllTrainings() {
        return trainingRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Training> selectTrainingsByTrainee(Long traineeId) {
        return trainingRepository.findByTraineeId(traineeId);
    }

    @Transactional(readOnly = true)
    public List<Training> selectTrainingsByTrainer(Long trainerId) {
        return trainingRepository.findByTrainerId(trainerId);
    }
}
