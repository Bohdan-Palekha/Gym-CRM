package com.gymcrm.storage;

import com.gymcrm.model.TrainingType;
import com.gymcrm.repository.TrainingTypeRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

//seeds the TrainingType reference rows, one per TrainingTypeName constant
//the Java enum is the source of truth (adding a constant adds a row), which is why this is code and not a Flyway migration
//idempotent: rows that already exist are skipped
//each repository call runs in its own short transaction, so this is safe in @PostConstruct
//(the schema is ready by then: Flyway/ddl run before the EntityManagerFactory the repository depends on)
@Component
public class DataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final TrainingTypeRepository trainingTypeRepository;

    public DataInitializer(TrainingTypeRepository trainingTypeRepository) {
        this.trainingTypeRepository = trainingTypeRepository;
    }

    @PostConstruct
    public void seedTrainingTypes() {
        log.info("DataInitializer: seeding TrainingType reference data...");
        for (TrainingType.TrainingTypeName name : TrainingType.TrainingTypeName.values()) {
            if (trainingTypeRepository.existsByTrainingTypeName(name)) {
                log.debug("TrainingType already exists, skipping: {}", name);
                continue;
            }
            try {
                TrainingType type = new TrainingType();
                type.setTrainingTypeName(name);
                trainingTypeRepository.save(type);
                log.debug("Inserted TrainingType: {}", name);
            } catch (DataIntegrityViolationException alreadyInserted) {
                //another instance starting at the same moment won the race: the unique constraint did its job
                log.debug("TrainingType {} was inserted concurrently, skipping", name);
            }
        }
        log.info("DataInitializer: TrainingType seeding complete");
    }
}
