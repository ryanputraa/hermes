package io.github.ryanputraa.hermes.capture;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface CapturedRequestRepository extends JpaRepository<CapturedRequest, Long> {

    long countByInboxId(long inboxId);

    @Query("select r.inbox.id, count(r) from CapturedRequest r group by r.inbox.id")
    List<Object[]> countPerInbox();

    /** Keeps only the newest {@code keep} requests of the inbox and returns how many went. */
    @Transactional
    default int trim(long inboxId, int keep) {
        List<Long> cut = idsNewestFirst(inboxId, PageRequest.of(keep, 1));
        return cut.isEmpty() ? 0 : deleteUpTo(inboxId, cut.getFirst());
    }

    @Query("select r from CapturedRequest r join fetch r.inbox where r.id = :id")
    Optional<CapturedRequest> findWithInbox(@Param("id") long id);

    @Query("select r from CapturedRequest r where r.inbox.id = :inbox and r.id < :before order by r.id desc")
    List<CapturedRequest> page(@Param("inbox") long inboxId, @Param("before") long beforeId, Pageable page);

    /** Ids newest first; used to find where the per-inbox limit cuts. */
    @Query("select r.id from CapturedRequest r where r.inbox.id = :inbox order by r.id desc")
    List<Long> idsNewestFirst(@Param("inbox") long inboxId, Pageable page);

    // Bulk deletes skip JPA cascades on purpose: the foreign keys cascade to deliveries in the database.
    @Modifying
    @Transactional
    @Query("delete from CapturedRequest r where r.inbox.id = :inbox and r.id <= :cutoff")
    int deleteUpTo(@Param("inbox") long inboxId, @Param("cutoff") long cutoffId);

    @Modifying
    @Transactional
    @Query("delete from CapturedRequest r where r.inbox.id = :inbox")
    int deleteByInbox(@Param("inbox") long inboxId);

    @Modifying
    @Transactional
    @Query("delete from CapturedRequest r where r.receivedAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
