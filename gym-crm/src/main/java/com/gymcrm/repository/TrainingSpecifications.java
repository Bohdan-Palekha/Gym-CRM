package com.gymcrm.repository;

import com.gymcrm.model.Trainee;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import com.gymcrm.model.TrainingType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Composable filters behind {@link TrainingRepository#findByTraineeCriteria} and {@code findByTrainerCriteria}. */
public final class TrainingSpecifications {

    private TrainingSpecifications() {
    }

    public static Specification<Training> forTrainee(String traineeUsername, LocalDate from, LocalDate to,
                                                     String trainerName, TrainingType.TrainingTypeName trainingType) {
        return (root, query, cb) -> {
            fetchAssociations(root, query);
            Join<Training, Trainee> trainee = root.join("trainee");
            Join<Training, Trainer> trainer = root.join("trainer");

            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(trainee.get("username"), traineeUsername));
            addDateRange(predicates, root, from, to, cb);
            if (hasText(trainerName)) {
                predicates.add(nameLike(trainer, trainerName, cb));
            }
            if (trainingType != null) {
                Join<Training, TrainingType> type = root.join("trainingType");
                predicates.add(cb.equal(type.get("trainingTypeName"), trainingType));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<Training> forTrainer(String trainerUsername, LocalDate from, LocalDate to,
                                                     String traineeName) {
        return (root, query, cb) -> {
            fetchAssociations(root, query);
            Join<Training, Trainer> trainer = root.join("trainer");
            Join<Training, Trainee> trainee = root.join("trainee");

            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(trainer.get("username"), trainerUsername));
            addDateRange(predicates, root, from, to, cb);
            if (hasText(traineeName)) {
                predicates.add(nameLike(trainee, traineeName, cb));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    //the three associations are EAGER: fetching them in the same statement avoids one extra SELECT per distinct row
    //(only for list queries, a fetch join is illegal in a count query)
    private static void fetchAssociations(Root<Training> root, CriteriaQuery<?> query) {
        Class<?> resultType = query.getResultType();
        if (resultType != Long.class && resultType != long.class) {
            root.fetch("trainee", JoinType.INNER);
            root.fetch("trainer", JoinType.INNER);
            root.fetch("trainingType", JoinType.INNER);
        }
    }

    private static void addDateRange(List<Predicate> predicates, Root<Training> root, LocalDate from, LocalDate to,
                                     CriteriaBuilder cb) {
        if (from != null) {
            predicates.add(cb.greaterThanOrEqualTo(root.get("trainingDate"), from));
        }
        if (to != null) {
            predicates.add(cb.lessThanOrEqualTo(root.get("trainingDate"), to));
        }
    }

    //case-insensitive "contains" on first OR last name
    private static Predicate nameLike(Join<Training, ?> user, String text,
                                      CriteriaBuilder cb) {
        String pattern = "%" + text.toLowerCase(Locale.ROOT) + "%";
        return cb.or(
                cb.like(cb.lower(user.get("firstName")), pattern),
                cb.like(cb.lower(user.get("lastName")), pattern));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
