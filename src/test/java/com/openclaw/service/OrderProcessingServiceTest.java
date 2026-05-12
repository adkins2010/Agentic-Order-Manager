package com.openclaw.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openclaw.model.Order;
import com.openclaw.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderProcessingServiceTest {

	@Mock
	private OrderRepository orderRepository;

	@Mock
	private RestTemplate restTemplate;

	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void persistsOrderWhenLlmReturnsConfirmationBlock() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("test-key");

		String llmText = """
				Thanks, Alice — your bed is confirmed.

				===ORDER_CONFIRMED===
				{
				  "customerName": "Alice Test",
				  "customerPhone": "+380501112233",
				  "deliveryAddress": "Kyiv, Khreshchatyk 1",
				  "notes": "Walnut stain",
				  "items": [
					{"productId": "1", "productName": "Loft Bed (Ash)", "quantity": 1, "unitPrice": 14990.0}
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
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

		String reply = service.handleMessage("TELEGRAM", "12345", "I want to order a bed");

		assertThat(reply).isEqualTo("Thanks, Alice — your bed is confirmed.");

		ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
		verify(orderRepository).save(orderCaptor.capture());

		Order saved = orderCaptor.getValue();
		assertThat(saved.getOrderNumber()).startsWith("TG-");
		assertThat(saved.getCustomerName()).isEqualTo("Alice Test");
		assertThat(saved.getCustomerPhone()).isEqualTo("+380501112233");
		assertThat(saved.getDeliveryAddress()).isEqualTo("Kyiv, Khreshchatyk 1");
		assertThat(saved.getNotes()).isEqualTo("Walnut stain");
		assertThat(saved.getStatus()).isEqualTo(Order.OrderStatus.PENDING);
		assertThat(saved.getItems()).hasSize(1);
		assertThat(saved.getItems().get(0).getOrder()).isSameAs(saved);
		assertThat(saved.getTotalUah()).isEqualByComparingTo("14990.0");
	}

	@Test
	void returnsFallbackMessageWhenConfirmationMarkersAreBroken() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("test-key");

		ObjectNode llmResponse = objectMapper.createObjectNode();
		llmResponse.putArray("choices")
				.add(objectMapper.createObjectNode()
						.set("message", objectMapper.createObjectNode().put("content", """
								Great, I have everything.

								===ORDER_CONFIRMED===
								{"customerName":"Alice Test"}
								""")));

		when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
				.thenReturn(ResponseEntity.ok(llmResponse));

		String reply = service.handleMessage("TELEGRAM", "12345", "I confirm");

		assertThat(reply).contains("team will contact you shortly");
		verify(orderRepository, never()).save(any(Order.class));
	}

	@Test
	void returnsHelpfulMessageWhenLlmKeyIsMissing() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("");

		String reply = service.handleMessage("TELEGRAM", "12345", "Hello");

		assertThat(reply).contains("OpenRouter API key is not configured");
	}

	@Test
	void fallsBackToIncomingUserNameWhenConfirmedJsonOmitsCustomerName() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("test-key");

		ObjectNode llmResponse = objectMapper.createObjectNode();
		llmResponse.putArray("choices")
				.add(objectMapper.createObjectNode()
						.set("message", objectMapper.createObjectNode().put("content", """
								Confirmed.

								===ORDER_CONFIRMED===
								{
								  "customerPhone": "+380991112233",
								  "deliveryAddress": "Dnipro, Central 7",
								  "notes": "",
								  "items": [
								    {"productName": "Loft Bed (Ash)", "quantity": 1, "unitPrice": 14990}
								  ]
								}
								===END_ORDER===
								""")));

		when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
				.thenReturn(ResponseEntity.ok(llmResponse));
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

		service.handleIncoming("TELEGRAM", "12345", "Alice From Telegram", "confirmed");

		ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
		verify(orderRepository).save(orderCaptor.capture());
		assertThat(orderCaptor.getValue().getCustomerName()).isEqualTo("Alice From Telegram");
	}

	@Test
	void sendsSystemPromptAsFirstOpenRouterMessage() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("test-key");

		ObjectNode llmResponse = objectMapper.createObjectNode();
		llmResponse.putArray("choices")
				.add(objectMapper.createObjectNode()
						.set("message", objectMapper.createObjectNode().put("content", "Hello back")));

		when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
				.thenReturn(ResponseEntity.ok(llmResponse));

		service.handleMessage("TELEGRAM", "12345", "Hello");

		ArgumentCaptor<HttpEntity> requestCaptor = ArgumentCaptor.forClass(HttpEntity.class);
		verify(restTemplate).postForEntity(eq("https://openrouter.ai/api/v1/chat/completions"), requestCaptor.capture(), eq(JsonNode.class));

		@SuppressWarnings("unchecked")
		Map<String, Object> body = (Map<String, Object>) requestCaptor.getValue().getBody();
		@SuppressWarnings("unchecked")
		List<Map<String, String>> messages = (List<Map<String, String>>) body.get("messages");

		assertThat(messages).isNotEmpty();
		assertThat(messages.get(0)).containsEntry("role", "system");
		assertThat(messages.get(1)).containsEntry("role", "user").containsEntry("content", "Hello");
		assertThat(requestCaptor.getValue().getHeaders().getFirst("Authorization")).isEqualTo("Bearer test-key");
	}

	@Test
	void returnsRateLimitedMessageWhenOpenRouterReturns429() {
		OrderProcessingService service = buildServiceWithOpenRouterKey("test-key");

		HttpHeaders rateLimitHeaders = new HttpHeaders();
		rateLimitHeaders.add("Retry-After", "1");
		HttpClientErrorException.TooManyRequests rateLimit =
				(HttpClientErrorException.TooManyRequests) HttpClientErrorException.create(
						HttpStatus.TOO_MANY_REQUESTS,
						"Too Many Requests",
						rateLimitHeaders,
						"{\"error\":\"free model temporarily rate-limited\"}".getBytes(StandardCharsets.UTF_8),
						StandardCharsets.UTF_8
				);

		when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(JsonNode.class)))
				.thenThrow(rateLimit);

		String reply = service.handleMessage("TELEGRAM", "12345", "Hello");

		assertThat(reply).isEqualTo("The AI model is busy right now. Please try again in about 20 seconds.");
	}

	private OrderProcessingService buildServiceWithOpenRouterKey(String apiKey) {
		OrderProcessingService service = new OrderProcessingService(
				new ConversationManager(),
				orderRepository,
				restTemplate,
				objectMapper);
		ReflectionTestUtils.setField(service, "openRouterApiKey", apiKey);
		ReflectionTestUtils.setField(service, "openRouterApiUrl", "https://openrouter.ai/api/v1/chat/completions");
		return service;
	}
}
