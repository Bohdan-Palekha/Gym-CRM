package com.gymcrm.storage;

import com.gymcrm.model.TrainingType;
import com.gymcrm.repository.TrainingTypeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@Import(DataInitializer.class)
@DisplayName("DataInitializer integration")
class DataInitializerIntegrationTest {

    @Autowired
    private TrainingTypeRepository trainingTypeRepository;
    @Autowired
    private DataInitializer dataInitializer;

    @Test
    @DisplayName("all five TrainingTypeName values are seeded on startup")
    void allTrainingTypesSeeded() {
        Set<TrainingType.TrainingTypeName> seeded = trainingTypeRepository.findAll().stream()
                .map(TrainingType::getTrainingTypeName)
                .collect(Collectors.toSet());
        assertEquals(Set.of(TrainingType.TrainingTypeName.values()), seeded);
    }

    @Test
    @DisplayName("each TrainingType row has a non-null generated id")
    void eachRowHasGeneratedId() {
        assertTrue(trainingTypeRepository.findAll().stream().allMatch(t -> t.getId() != null));
    }

    @Test
    @DisplayName("no duplicate rows exist per TrainingTypeName (idempotent seeding)")
    void noDuplicates() {
        List<TrainingType> all = trainingTypeRepository.findAll();
        assertEquals(TrainingType.TrainingTypeName.values().length, all.size());
    }

    @Test
    @DisplayName("seeding again (second instance, restart) inserts nothing")
    void seedingTwice_isIdempotent() {
        dataInitializer.seedTrainingTypes();
        assertEquals(TrainingType.TrainingTypeName.values().length, trainingTypeRepository.count());
    }
}
