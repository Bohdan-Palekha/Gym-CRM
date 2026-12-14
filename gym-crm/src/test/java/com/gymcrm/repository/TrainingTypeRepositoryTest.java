package com.gymcrm.repository;

import com.gymcrm.storage.DataInitializer;
import com.gymcrm.model.TrainingType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@Import(DataInitializer.class)
@DisplayName("TrainingTypeRepository")
class TrainingTypeRepositoryTest {

    @Autowired
    private TrainingTypeRepository trainingTypeRepository;

    @Nested
    @DisplayName("findAll")
    class FindAll {

        @Test
        @DisplayName("returns exactly five seeded training types")
        void returnsFiveTypes() {
            List<TrainingType> all = trainingTypeRepository.findAll();
            assertEquals(TrainingType.TrainingTypeName.values().length, all.size());
        }

        @Test
        @DisplayName("every returned row has a non-null id")
        void everyRowHasId() {
            trainingTypeRepository.findAll().forEach(t -> assertNotNull(t.getId()));
        }

        @Test
        @DisplayName("all enum values are present")
        void allEnumValuesPresent() {
            List<TrainingType> all = trainingTypeRepository.findAll();
            for (TrainingType.TrainingTypeName name : TrainingType.TrainingTypeName.values()) {
                assertTrue(
                        all.stream().anyMatch(t -> t.getTrainingTypeName() == name),
                        "Missing TrainingTypeName: " + name);
            }
        }
    }

    @Nested
    @DisplayName("findByName")
    class FindByName {

        @Test
        @DisplayName("YOGA row is found and id is non-null")
        void yoga_isFound() {
            Optional<TrainingType> result = trainingTypeRepository.findByName(
                    TrainingType.TrainingTypeName.YOGA);
            assertTrue(result.isPresent());
            assertNotNull(result.get().getId());
            assertEquals(TrainingType.TrainingTypeName.YOGA,
                    result.get().getTrainingTypeName());
        }

        @Test
        @DisplayName("FITNESS row is found")
        void fitness_isFound() {
            assertTrue(trainingTypeRepository.findByName(
                    TrainingType.TrainingTypeName.FITNESS).isPresent());
        }

        @Test
        @DisplayName("ZUMBA row is found")
        void zumba_isFound() {
            assertTrue(trainingTypeRepository.findByName(
                    TrainingType.TrainingTypeName.ZUMBA).isPresent());
        }

        @Test
        @DisplayName("STRETCHING row is found")
        void stretching_isFound() {
            assertTrue(trainingTypeRepository.findByName(
                    TrainingType.TrainingTypeName.STRETCHING).isPresent());
        }

        @Test
        @DisplayName("RESISTANCE row is found")
        void resistance_isFound() {
            assertTrue(trainingTypeRepository.findByName(
                    TrainingType.TrainingTypeName.RESISTANCE).isPresent());
        }

        @Test
        @DisplayName("null argument returns empty Optional without exception")
        void nullName_returnsEmpty() {
            Optional<TrainingType> result = trainingTypeRepository.findByName(null);
            assertTrue(result.isEmpty());
        }
    }
}
