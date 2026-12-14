package com.gymcrm.repository;

import com.gymcrm.model.Trainer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TrainerRepository extends JpaRepository<Trainer, Long> {

    Optional<Trainer> findByUsername(String username);

    /** Legacy DAO contract: update = merge. {@code save} merges when the entity already has an id. */
    default Trainer update(Trainer trainer) {
        return save(trainer);
    }

    /**
     * Active trainers not yet in the given trainee's trainer list. NOT EXISTS rather than NOT IN: same result, no
     * NULL pitfalls, and the optimizer can turn it into an anti-join.
     */
    @Query("""
            select tr from Trainer tr
            where tr.active = true
              and not exists (
                  select 1 from Trainee te join te.trainers t
                  where te.username = :username and t.id = tr.id)
            """)
    List<Trainer> findActiveNotAssignedToTrainee(@Param("username") String traineeUsername);
}
