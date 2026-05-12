package com.openclaw.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openclaw.model.Order;
import com.openclaw.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
class OrderProcessingServicePersistenceIntegrationTest {

    @Autowired
    private OrderRepository orderRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void persistsWhatsAppOrderAndItemsToDatabase() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        OrderProcessingService service = new OrderProcessingService(
                new ConversationManager(),
                orderRepository,
                restTemplate,
                objectMapper);
        ReflectionTestUtils.setField(service, "llmApiKey", "test-key");

        String llmText = """
                Perfect, your order is locked in.

                ===ORDER_CONFIRMED===
                {
                  "customerName": "Bob Buyer",
                  "customerPhone": "+380671234567",
                  "deliveryAddress": "Lviv, Svobody 10",
                  "notes": "Need dark oak finish",
                  "items": [
                    {"productId": "1", "productName": "Loft Bed (Ash)", "quantity": 2, "unitPrice": 15990.0},
                    {"productId": "2", "productName": "Bedside Table", "quantity": 1, "unitPrice": 2300.0}
                  ]
                }
                ===END_ORDER===
                """;

        ObjectNode llmResponse = objectMapper.createObjectNode();
        llmResponse.putArray("choices")
                .add(objectMapper.createObjectNode()
                        .set("message", objectMapper.createObjectNode().put("content", llmText)));

        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(llmResponse));

        String reply = service.handleIncoming("WHATSAPP", "380671234567", "Bob Buyer", "Confirmed");

        assertThat(reply).isEqualTo("Perfect, your order is locked in.");

        List<Order> orders = orderRepository.findAll();
        assertThat(orders).hasSize(1);

        Order saved = orders.get(0);
        assertThat(saved.getOrderNumber()).startsWith("WA-");
        assertThat(saved.getCustomerName()).isEqualTo("Bob Buyer");
        assertThat(saved.getCustomerPhone()).isEqualTo("+380671234567");
        assertThat(saved.getDeliveryAddress()).isEqualTo("Lviv, Svobody 10");
        assertThat(saved.getStatus()).isEqualTo(Order.OrderStatus.PENDING);
        assertThat(saved.getTotalUah()).isEqualByComparingTo("34280.0");
        assertThat(saved.getItems()).hasSize(2);
        assertThat(saved.getItems()).allSatisfy(item -> assertThat(item.getOrder()).isNotNull());
    }

    @Test
    void doesNotPersistOrderWhenConfirmedItemsAreInvalid() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        OrderProcessingService service = new OrderProcessingService(
                new ConversationManager(),
                orderRepository,
                restTemplate,
                objectMapper);
        ReflectionTestUtils.setField(service, "llmApiKey", "test-key");

        ObjectNode llmResponse = objectMapper.createObjectNode();
        llmResponse.putArray("choices")
                .add(objectMapper.createObjectNode()
                        .set("message", objectMapper.createObjectNode().put("content", """
                                Order noted.

                                ===ORDER_CONFIRMED===
                                {
                                  "customerName": "Broken Order",
                                  "customerPhone": "+380671111111",
                                  "deliveryAddress": "Odesa",
                                  "notes": "",
                                  "items": [
                                    {"productName": "", "quantity": 1, "unitPrice": 0}
                                  ]
                                }
                                ===END_ORDER===
                                """)));

        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(llmResponse));

        String reply = service.handleIncoming("WHATSAPP", "380671111111", "Broken Order", "Confirmed");

        assertThat(reply).contains("team will contact you shortly");
        assertThat(orderRepository.findAll()).isEmpty();
    }
}
