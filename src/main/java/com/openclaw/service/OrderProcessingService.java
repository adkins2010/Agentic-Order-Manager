package com.openclaw.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclaw.model.ConversationSession;
import com.openclaw.model.MenuCatalog;
import com.openclaw.model.Order;
import com.openclaw.model.OrderItem;
import com.openclaw.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LLM-powered order service. Uses chat-completions with a rolling conversation history.
 * When the assistant confirms an order it emits a structured JSON block that this
 * service parses to persist the Order entity.
 */
@Service
public class OrderProcessingService {

    private static final Logger log = LoggerFactory.getLogger(OrderProcessingService.class);
    private static final String DEFAULT_LLM_BASE_URL = "https://openrouter.ai/api/v1";
    private static final String DEFAULT_MODEL = "openai/gpt-4o-mini";
    private static final String CLAUDE_API_URL = "https://api.anthropic.com/v1/messages";
    private static final String MODEL = "claude-opus-4-6";
    private static final String ORDER_CONFIRMED_MARKER = "===ORDER_CONFIRMED===";
    private static final String ORDER_END_MARKER = "===END_ORDER===";

    private final ConversationManager conversationManager;
    private final OrderRepository orderRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final AtomicInteger orderCounter = new AtomicInteger(1000);

    @Value("${anthropic.api.key}")
    private String anthropicApiKey;

    @Value("${llm.api-key:}")
    private String llmApiKey;

    @Value("${llm.base-url:" + DEFAULT_LLM_BASE_URL + "}")
    private String llmBaseUrl;

    @Value("${llm.model:" + DEFAULT_MODEL + "}")
    private String llmModel;

    @Value("${llm.max-tokens:1024}")
    private int llmMaxTokens;

    @Value("${llm.http-referer:}")
    private String llmHttpReferer;

    @Value("${llm.app-title:Agentic-Order-Manager}")
    private String llmAppTitle;

    @Value("${openrouter.api.url:https://openrouter.ai/api/v1/chat/completions}")
    private String openRouterApiUrl;

    @Value("${openrouter.api.key:}")
    private String openRouterApiKey;

    @Value("${openrouter.model:openai/gpt-4o-mini}")
    private String openRouterModel;

    @Value("${openrouter.max-tokens:1200}")
    private int openRouterMaxTokens;

    @Value("${openrouter.temperature:0.2}")
    private double openRouterTemperature;

    @Value("${openrouter.retry.max-attempts:2}")
    private int openRouterRetryMaxAttempts;

    @Value("${openrouter.retry.default-delay-ms:1000}")
    private long openRouterRetryDefaultDelayMs;

    @Value("${openrouter.retry.max-delay-ms:5000}")
    private long openRouterRetryMaxDelayMs;

    @Value("${openrouter.fallback-models:}")
    private String openRouterFallbackModels;

    public OrderProcessingService(ConversationManager conversationManager,
                                  OrderRepository orderRepository,
                                  RestTemplate restTemplate,
                                  ObjectMapper objectMapper) {
        this.conversationManager = conversationManager;
        this.orderRepository = orderRepository;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    // ── System prompt ─────────────────────────────────────────────────────────

    private String buildSystemPrompt() {
        return """
            You are an AI sales assistant for Lite Company, a Ukrainian furniture manufacturer
            specialising in handcrafted solid wood beds. You help customers choose and order
            beds via Telegram or WhatsApp chat.

            YOUR PERSONALITY:
            - Warm, knowledgeable, and consultative — like a helpful showroom assistant
            - You genuinely help customers find the right bed for their needs and budget
            - You speak the customer's language: if they write in Ukrainian, reply in Ukrainian;
              if in Russian, reply in Russian; otherwise default to English.
            - You are concise — this is a chat app, not an email. Keep replies short.

            YOUR GOALS (in order):
            1. Understand what the customer needs (style, budget, material, colour preference)
            2. Recommend 1–3 specific products from the catalog below
            3. Once they have chosen, collect: full name, phone number, delivery address
            4. Confirm the order, then emit the ORDER_CONFIRMED JSON block

            CATALOG:
            """ + MenuCatalog.getCatalogContext() + """

            BUSINESS RULES:
            - Prices are in UAH (Ukrainian Hryvnia)
            - Delivery is FREE across Ukraine
            - Lead time: 2–4 weeks (handmade furniture)
            - Custom colours/stains available: https://lite.in.ua/ua/cp74189-varianty-tonirovki.html
            - 12-month warranty on all products
            - Company phone: +380 (50) 760-14-40

            WHEN THE ORDER IS CONFIRMED:
            After the customer confirms, and you have all of: name, phone, address —
            end your reply with this exact block. No text after it.

            ===ORDER_CONFIRMED===
            {
              "customerName": "Full Name",
              "customerPhone": "+380XXXXXXXXX",
              "deliveryAddress": "Full delivery address",
              "notes": "any special requests, or empty string",
              "items": [
                {"productId": "1", "productName": "Loft Bed (Ash)", "quantity": 1, "unitPrice": 14990.0}
              ]
            }
            ===END_ORDER===

            Only emit this block once, when ALL details are confirmed by the customer.
            Never emit it speculatively or before getting all required fields.
            """;
    }

    // ── Main entry point ──────────────────────────────────────────────────────

    public String handleIncoming(String source, String userId, String userName, String text) {
        String normalizedSource = source == null ? "UNKNOWN" : source.trim().toUpperCase();
        String normalizedUserId = userId == null ? "anonymous" : userId.trim();
        String message = text == null ? "" : text.trim();

        log.info("Incoming message [{}:{}] {}", normalizedSource, normalizedUserId, message);

        if (!StringUtils.hasText(message)) {
            return "Please send the bed model you want, or describe the style and size you need.";
        }

        ConversationSession session = conversationManager.getOrCreate(normalizedSource + ":" + normalizedUserId);
        session.setSource(normalizedSource);
        session.setUserId(normalizedUserId);
        session.addMessage("user", message);

        String assistantReply = callLlm(session.getMessageHistory());

        String cleanReply = assistantReply;

        if (assistantReply.contains(ORDER_CONFIRMED_MARKER)) {
            cleanReply = handleOrderConfirmation(normalizedSource, normalizedUserId, userName, assistantReply);
        }

        session.addMessage("assistant", cleanReply);
        return cleanReply;
    }

    public String handleMessage(String source, String userId, String text) {
        return handleIncoming(source, userId, null, text);
    }

    String callLlm(List<Map<String, String>> history) {
        log.info("Calling LLM with history: {}", history);
        return callOpenRouter(history);
    }

    // ── Claude API call ───────────────────────────────────────────────────────

    String callClaude(List<Map<String, String>> history) {
        if (!StringUtils.hasText(anthropicApiKey)) {
            return "Lite Company bot is running, but the Claude API key is not configured yet. Set anthropic.api.key to enable live order conversations.";
        }

        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", MODEL);
            body.put("max_tokens", 1024);
            body.put("system", buildSystemPrompt());
            body.put("messages", history);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-api-key", anthropicApiKey);
            headers.set("anthropic-version", "2023-06-01");

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                    CLAUDE_API_URL, request, JsonNode.class);

            JsonNode responseBody = response.getBody();
            if (response.getStatusCode().is2xxSuccessful() && responseBody != null) {
                JsonNode content = responseBody.path("content");
                if (content.isArray() && !content.isEmpty()) {
                    return content.get(0).path("text").asText("");
                }
            }
            log.error("Claude API non-2xx: {}", response.getStatusCode());
        } catch (Exception e) {
            log.error("Claude API error: {}", e.getMessage(), e);
        }
        return "Sorry, I'm having a technical issue right now. Please try again in a moment!";
    }

    private String callOpenRouter(List<Map<String, String>> history) {
        if (!StringUtils.hasText(openRouterApiKey)) {
            return "OpenRouter API key is not configured. Please set OPENROUTER_API_KEY.";
        }

        List<Map<String, String>> messages = buildOpenRouterMessages(history);
        List<String> modelsToTry = resolveModelsToTry();
        int maxAttempts = Math.max(1, openRouterRetryMaxAttempts);

        for (String model : modelsToTry) {
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    HttpEntity<Map<String, Object>> entity = new HttpEntity<>(buildRequestBody(model, messages), buildOpenRouterHeaders());
                    ResponseEntity<JsonNode> response = restTemplate.postForEntity(openRouterApiUrl, entity, JsonNode.class);

                    JsonNode body = response.getBody();
                    if (body == null) {
                        return "I could not get a response from the AI service.";
                    }

                    String content = extractAssistantContent(body);
                    if (!StringUtils.hasText(content)) {
                        return "The AI service returned an unexpected response format.";
                    }
                    return content;
                } catch (HttpClientErrorException.TooManyRequests tooManyRequests) {
                    long waitMs = computeRetryDelayMs(tooManyRequests, attempt);
                    boolean hasNextAttempt = attempt < maxAttempts;
                    boolean hasFallbackModel = !model.equals(modelsToTry.get(modelsToTry.size() - 1));

                    log.warn("OpenRouter rate limited for model {} (attempt {}/{}): {}",
                            model,
                            attempt,
                            maxAttempts,
                            tooManyRequests.getResponseBodyAsString(StandardCharsets.UTF_8));

                    if (hasNextAttempt) {
                        if (!sleepBeforeRetry(waitMs)) {
                            return rateLimitedMessage();
                        }
                        continue;
                    }

                    if (hasFallbackModel) {
                        log.info("Falling back to next OpenRouter model after repeated rate limits: {}", model);
                        break;
                    }

                    return rateLimitedMessage();
                } catch (HttpClientErrorException httpError) {
                    log.error("OpenRouter HTTP error for model {}: status={} body={}",
                            model,
                            httpError.getStatusCode(),
                            httpError.getResponseBodyAsString(StandardCharsets.UTF_8),
                            httpError);
                    return "Sorry, I had trouble reaching the AI service. Please try again.";
                } catch (Exception ex) {
                    log.error("OpenRouter call failed for model {}", model, ex);
                    return "Sorry, I had trouble reaching the AI service. Please try again.";
                }
            }
        }

        return busyMessage();
    }

    private List<Map<String, String>> buildOpenRouterMessages(List<Map<String, String>> history) {
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", buildSystemPrompt()));

        for (Map<String, String> message : history) {
            String role = message.getOrDefault("role", "user");
            String content = message.getOrDefault("content", "");
            if (!StringUtils.hasText(content)) {
                continue;
            }
            if (!role.equals("system") && !role.equals("user") && !role.equals("assistant")) {
                role = "user";
            }
            messages.add(Map.of("role", role, "content", content));
        }
        return messages;
    }

    private Map<String, Object> buildRequestBody(String model, List<Map<String, String>> messages) {
        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("messages", messages);
        requestBody.put("temperature", openRouterTemperature);
        requestBody.put("max_tokens", openRouterMaxTokens);
        return requestBody;
    }

    private HttpHeaders buildOpenRouterHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(openRouterApiKey);
        headers.set("HTTP-Referer", "http://localhost:8080");
        headers.set("X-Title", "Agentic Order Manager Demo");
        return headers;
    }

    private List<String> resolveModelsToTry() {
        List<String> models = new ArrayList<>();
        if (StringUtils.hasText(openRouterModel)) {
            models.add(openRouterModel.trim());
        }
        if (StringUtils.hasText(openRouterFallbackModels)) {
            Arrays.stream(openRouterFallbackModels.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .filter(model -> !models.contains(model))
                    .forEach(models::add);
        }
        if (models.isEmpty()) {
            models.add(DEFAULT_MODEL);
        }
        return models;
    }

    private long computeRetryDelayMs(HttpClientErrorException.TooManyRequests tooManyRequests, int attempt) {
        String retryAfter = tooManyRequests.getResponseHeaders() != null
                ? tooManyRequests.getResponseHeaders().getFirst("Retry-After")
                : null;
        long fallback = openRouterRetryDefaultDelayMs * Math.max(1, attempt);
        long parsed = fallback;
        if (StringUtils.hasText(retryAfter)) {
            try {
                parsed = Long.parseLong(retryAfter.trim()) * 1000L;
            } catch (NumberFormatException ignored) {
                parsed = fallback;
            }
        }
        return Math.max(200L, Math.min(parsed, openRouterRetryMaxDelayMs));
    }

    private boolean sleepBeforeRetry(long waitMs) {
        try {
            Thread.sleep(waitMs);
            return true;
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private String rateLimitedMessage() {
        return "The AI model is temporarily rate-limited. Please try again in 20 seconds.";
    }

    private String busyMessage() {
        return "The AI service is temporarily busy. Please try again in a few seconds.";
    }

    private String extractAssistantContent(JsonNode responseBody) {
        JsonNode contentNode = responseBody.path("choices").path(0).path("message").path("content");

        if (contentNode.isTextual()) {
            return contentNode.asText("").trim();
        }

        if (contentNode.isArray()) {
            StringBuilder combined = new StringBuilder();
            for (JsonNode part : contentNode) {
                String text = blankToNull(part.path("text").asText(null));
                if (text != null) {
                    if (combined.length() > 0) {
                        combined.append('\n');
                    }
                    combined.append(text);
                }
            }
            return combined.toString().trim();
        }

        return "";
    }

    private String normalizeBaseUrl(String baseUrl) {
        String normalized = StringUtils.hasText(baseUrl) ? baseUrl.trim() : DEFAULT_LLM_BASE_URL;
        return normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
    }

    // ── Parse order JSON and persist ──────────────────────────────────────────

    private String handleOrderConfirmation(String source, String userId, String userName, String fullReply) {
        try {
            String conversationalPart = extractConversationalReply(fullReply);
            JsonNode data = objectMapper.readTree(extractConfirmedOrderJson(fullReply));

            Order order = buildOrder(source, userId, userName, data);
            orderRepository.save(order);

            log.info("🛏️ Order saved: {} | {} | ₴{}", order.getOrderNumber(), order.getCustomerName(), order.getTotalUah());

            return StringUtils.hasText(conversationalPart)
                    ? conversationalPart
                    : String.format(
                            "✅ Order %s placed! Total: ₴%s. We'll contact you soon to arrange delivery.",
                            order.getOrderNumber(),
                            order.getTotalUah().setScale(0, RoundingMode.HALF_UP).toPlainString());

        } catch (Exception e) {
            log.error("Failed to parse order JSON: {}", e.getMessage(), e);
            return "Your order has been noted! Our team will contact you shortly to confirm everything.";
        }
    }

    private String extractConversationalReply(String fullReply) {
        int markerIndex = fullReply.indexOf(ORDER_CONFIRMED_MARKER);
        return markerIndex >= 0 ? fullReply.substring(0, markerIndex).trim() : fullReply.trim();
    }

    private String extractConfirmedOrderJson(String fullReply) {
        int markerIndex = fullReply.indexOf(ORDER_CONFIRMED_MARKER);
        int jsonStart = markerIndex + ORDER_CONFIRMED_MARKER.length();
        int jsonEnd = fullReply.indexOf(ORDER_END_MARKER);

        if (markerIndex < 0 || jsonEnd < 0 || jsonEnd <= jsonStart) {
            throw new IllegalArgumentException("Order confirmation markers are incomplete");
        }
        return fullReply.substring(jsonStart, jsonEnd).trim();
    }

    private Order buildOrder(String source, String userId, String userName, JsonNode data) {
        List<OrderItem> items = parseItems(data.path("items"));
        BigDecimal total = items.stream()
                .map(this::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Order order = new Order();
        order.setOrderNumber(buildOrderNumber(source));
        order.setSource(source);
        order.setCustomerId(userId);
        order.setCustomerName(firstNonBlank(
                blankToNull(data.path("customerName").asText(null)),
                userName,
                userId));
        order.setCustomerPhone(blankToNull(data.path("customerPhone").asText(null)));
        order.setDeliveryAddress(blankToNull(data.path("deliveryAddress").asText(null)));
        order.setNotes(blankToNull(data.path("notes").asText(null)));
        order.setTotalUah(total);
        order.setCreatedAt(Instant.now());
        order.setStatus(Order.OrderStatus.PENDING);
        order.setItems(items);

        for (OrderItem item : items) {
            item.setOrder(order);
        }
        return order;
    }

    private List<OrderItem> parseItems(JsonNode itemsNode) {
        if (!itemsNode.isArray() || itemsNode.size() == 0) {
            throw new IllegalArgumentException("Confirmed order did not contain any items");
        }

        List<OrderItem> items = new ArrayList<>();
        for (JsonNode itemNode : itemsNode) {
            String productName = blankToNull(itemNode.path("productName").asText(null));
            BigDecimal unitPrice = parseMoney(itemNode.path("unitPrice"));
            int quantity = Math.max(1, itemNode.path("quantity").asInt(1));

            if (!StringUtils.hasText(productName) || unitPrice.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            OrderItem item = new OrderItem();
            item.setProductName(productName);
            item.setQuantity(quantity);
            item.setUnitPriceUah(unitPrice);
            items.add(item);
        }

        if (items.isEmpty()) {
            throw new IllegalArgumentException("Confirmed order items were empty after validation");
        }
        return items;
    }

    private BigDecimal parseMoney(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return BigDecimal.ZERO;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        try {
            return new BigDecimal(blankToNull(node.asText()) == null ? "0" : node.asText().trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private BigDecimal lineTotal(OrderItem item) {
        return item.getUnitPriceUah().multiply(BigDecimal.valueOf(item.getQuantity()));
    }

    private String buildOrderNumber(String source) {
        String prefix = "TELEGRAM".equalsIgnoreCase(source) ? "TG" : "WA";
        return prefix + "-" + orderCounter.incrementAndGet();
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value.trim();
            }
        }
        return null;
    }
}
