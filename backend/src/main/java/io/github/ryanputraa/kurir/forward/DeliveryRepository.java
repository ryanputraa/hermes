package io.github.ryanputraa.kurir.forward;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    List<Delivery> findByRequestIdOrderByIdAsc(long requestId);
}
