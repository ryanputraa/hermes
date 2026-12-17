package io.github.ryanputraa.hermes.forward;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    List<Delivery> findByRequestIdOrderByIdAsc(long requestId);

    List<Delivery> findByRequestIdInOrderByIdAsc(Collection<Long> requestIds);
}
