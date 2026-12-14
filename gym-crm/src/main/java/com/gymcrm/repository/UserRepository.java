package com.gymcrm.repository;

import com.gymcrm.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/** Spring Data repository over the abstract {@link User} root of the JOINED hierarchy (trainees and trainers). */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    /** Every username, to seed the in-memory collision registry of {@code UsernameService} at startup. */
    @Query("select u.username from User u")
    List<String> findAllUsernames();

    /** Legacy DAO contract: update = merge. {@code save} merges when the entity already has an id. */
    default User update(User user) {
        return save(user);
    }
}
