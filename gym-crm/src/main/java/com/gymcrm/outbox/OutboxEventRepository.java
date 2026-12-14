package com.gymcrm.outbox;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * Oldest unsent rows first, locked for the caller's transaction (SELECT ... FOR UPDATE). With several gym-crm
     * instances a second relay waits for the first to commit instead of overtaking it: that keeps the publish order
     * (ADD before the DELETE of the same training) across instances. Batches are small, so the wait is short.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<OutboxEvent> findBySentAtIsNullOrderByIdAsc(Pageable pageable);

    long countBySentAtIsNull();

    @Modifying
    @Query("delete from OutboxEvent e where e.sentAt is not null and e.sentAt < :cutoff")
    int deleteSentBefore(@Param("cutoff") LocalDateTime cutoff);
}
