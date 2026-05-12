package com.openclaw.repository;

import com.openclaw.model.Order;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class OrderRepositoryTest {

	@Autowired
	private OrderRepository orderRepository;

	@Test
	void findsPendingOrdersOlderThanCutoff() {
		Order oldPending = buildOrder("TG-1001", Order.OrderStatus.PENDING, Instant.now().minusSeconds(60 * 60 * 30));
		Order recentPending = buildOrder("TG-1002", Order.OrderStatus.PENDING, Instant.now().minusSeconds(60 * 60));
		Order oldConfirmed = buildOrder("TG-1003", Order.OrderStatus.CONFIRMED, Instant.now().minusSeconds(60 * 60 * 30));

		orderRepository.save(oldPending);
		orderRepository.save(recentPending);
		orderRepository.save(oldConfirmed);

		var results = orderRepository.findByStatusAndCreatedAtBefore(
				Order.OrderStatus.PENDING,
				Instant.now().minusSeconds(60 * 60 * 24));

		assertThat(results)
				.extracting(Order::getOrderNumber)
				.containsExactly("TG-1001");
	}

	private Order buildOrder(String orderNumber, Order.OrderStatus status, Instant createdAt) {
		Order order = new Order();
		order.setOrderNumber(orderNumber);
		order.setSource("TELEGRAM");
		order.setCustomerId(orderNumber.toLowerCase());
		order.setCustomerName("Test Customer");
		order.setStatus(status);
		order.setCreatedAt(createdAt);
		order.setTotalUah(BigDecimal.valueOf(14990));
		return order;
	}
}


