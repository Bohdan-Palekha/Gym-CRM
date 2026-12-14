package com.gymcrm.outbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Cheap, silent "is anything waiting?" check for the relay's one-second poll.
 * <p>
 * It deliberately uses plain JDBC instead of the repository: hibernate's {@code show-sql} (on in the local and dev
 * profiles) prints every statement it runs, so polling through the ORM would write the full entity SELECT to the
 * console every second even when the outbox is empty. The ORM query now only runs when there is work to do, and then
 * its output is meaningful. The statement is an index lookup on {@code (sent_at, id)} that stops at the first row.
 */
@Component
public class OutboxProbe {

    private final JdbcTemplate jdbcTemplate;

    public OutboxProbe(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean hasPending() {
        //queryForList(sql, Class): unambiguous, unlike query(sql, lambda) which matches both ResultSetExtractor and RowCallbackHandler
        return !jdbcTemplate.queryForList("SELECT 1 FROM outbox_event WHERE sent_at IS NULL LIMIT 1", Integer.class).isEmpty();
    }

    public long pendingCount() {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE sent_at IS NULL", Long.class);
        return count == null ? 0 : count;
    }
}
