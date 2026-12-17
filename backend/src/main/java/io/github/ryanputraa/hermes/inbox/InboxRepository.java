package io.github.ryanputraa.hermes.inbox;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InboxRepository extends JpaRepository<Inbox, Long> {

    Optional<Inbox> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<Inbox> findAllByOrderByCreatedAtDescIdDesc();
}
