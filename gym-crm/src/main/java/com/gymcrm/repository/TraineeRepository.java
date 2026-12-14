package com.gymcrm.repository;

import com.gymcrm.exception.EntityNotFoundException;
import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

public interface TraineeRepository extends JpaRepository<Trainee, Long> {

    Optional<Trainee> findByUsername(String username);

    /** Legacy DAO contract: update = merge. {@code save} merges when the entity already has an id. */
    default Trainee update(Trainee trainee) {
        return save(trainee);
    }

    /** Unknown usernames raise the domain exception (mapped to 404), unlike the silent {@code deleteById}. */
    default void deleteByUsername(String username) {
        Trainee trainee = findByUsername(username).orElseThrow(() ->
                new EntityNotFoundException("Trainee not found for delete: username=" + username));
        delete(trainee);
    }

    default Trainee updateTrainers(String traineeUsername, List<Trainer> newTrainers) {
        Trainee trainee = findByUsername(traineeUsername).orElseThrow(() ->
                new EntityNotFoundException("Trainee not found: username=" + traineeUsername));
        trainee.setTrainers(new HashSet<>(newTrainers));
        return save(trainee);
    }
}
