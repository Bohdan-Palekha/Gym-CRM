package com.gymcrm.repository;

import com.gymcrm.model.TrainingType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TrainingTypeRepository extends JpaRepository<TrainingType, Long> {

    @Query("select t from TrainingType t where t.trainingTypeName = :name")
    Optional<TrainingType> findByName(@Param("name") TrainingType.TrainingTypeName name);

    boolean existsByTrainingTypeName(TrainingType.TrainingTypeName name);
}
