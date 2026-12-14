package com.gymcrm.repository;

import com.gymcrm.model.Training;
import com.gymcrm.model.TrainingType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface TrainingRepository extends JpaRepository<Training, Long>, JpaSpecificationExecutor<Training> {

    //explicit queries: Training also exposes getTraineeId()/getTrainerId() helper getters, which would make
    //derived-query property resolution ambiguous (traineeId vs trainee.id)
    @Query("select t from Training t where t.trainee.id = :traineeId")
    List<Training> findByTraineeId(@Param("traineeId") Long traineeId);

    @Query("select t from Training t where t.trainer.id = :trainerId")
    List<Training> findByTrainerId(@Param("trainerId") Long trainerId);

    /** Bulk delete in one statement; returns the number of rows removed. */
    @Modifying(flushAutomatically = true)
    @Query("delete from Training t where t.trainee.id = :traineeId")
    int deleteByTraineeId(@Param("traineeId") Long traineeId);

    /** Trainee's trainings, every filter except the username optional (null or blank = ignored). */
    default List<Training> findByTraineeCriteria(String traineeUsername, LocalDate from, LocalDate to,
                                                 String trainerName, TrainingType.TrainingTypeName trainingType) {
        return findAll(TrainingSpecifications.forTrainee(traineeUsername, from, to, trainerName, trainingType));
    }

    /** Trainer's trainings, every filter except the username optional (null or blank = ignored). */
    default List<Training> findByTrainerCriteria(String trainerUsername, LocalDate from, LocalDate to,
                                                 String traineeName) {
        return findAll(TrainingSpecifications.forTrainer(trainerUsername, from, to, traineeName));
    }
}
