// java
package com.openclaw.repository;

import com.openclaw.model.Order;
import com.openclaw.model.Order.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findAllByOrderByCreatedAtDesc();
    List<Order> findByStatusAndCreatedAtBefore(OrderStatus status, Instant cutoff);
}