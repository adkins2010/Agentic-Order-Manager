package com.openclaw.bot.openclaw;

import com.fasterxml.jackson.databind.JsonNode;
import com.openclaw.service.OrderProcessingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;

/**
 * Receives inbound messages forwarded from the OpenClaw Gateway.
 *
 * OpenClaw is configured with a hooks.mapping that POSTs every incoming
 * WhatsApp/Telegram message to this endpoint. We process it with the same
 * Claude-powered OrderProcessingService and return the reply text.
 * OpenClaw then delivers the reply back to the customer on the correct channel.
 *
 * Request shape (from OpenClaw custom mapping transform):
 * {
 *   "userId":   "123456789",          // Telegram chat ID or WhatsApp phone number
 *   "source":   "TELEGRAM",           // or "WHATSAPP"
 *   "message":  "I want a bed",       // raw customer text
 *   "channel":  "telegram"            // openclaw channel name (for reply routing)
 * }
 *
 * Response shape (consumed by OpenClaw mapping, deliver=true):
 * {
 *   "reply": "Here are our beds..."
 * }
 */
@RestController
@RequestMapping("/webhook/openclaw")
@ConditionalOnExpression("'${bot.mode:openclaw}' == 'openclaw' || '${bot.mode:openclaw}' == 'all'")
public class OpenClawWebhookController {

    private static final Logger log = LoggerFactory.getLogger(OpenClawWebhookController.class);

    private final OrderProcessingService orderService;
    private final OpenClawReplyClient replyClient;

    public OpenClawWebhookController(OrderProcessingService orderService, OpenClawReplyClient replyClient) {
        this.orderService = orderService;
        this.replyClient = replyClient;
    }

    @Value("${openclaw.webhook.token}")
    private String webhookToken;

    /**
     * Main message handler.
     * OpenClaw POSTs here with a Bearer token for auth.
     */
    @PostMapping("/message")
    public ResponseEntity<Map<String, String>> handleMessage(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody JsonNode body) {

        // Verify the shared secret token
        if (!isAuthorized(authHeader)) {
            log.warn("⛔ Unauthorized OpenClaw webhook request");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String userId  = body.path("userId").asText();
        String source  = body.path("source").asText("TELEGRAM").toUpperCase(Locale.ROOT);
        String message = body.path("message").asText();
        String to      = body.path("to").asText(userId);    // recipient for reply
        String channel = body.path("channel").asText("telegram").toLowerCase(Locale.ROOT);

        if (userId.isBlank() || message.isBlank()) {
            log.warn("⚠️ OpenClaw webhook: missing userId or message");
            return ResponseEntity.badRequest().build();
        }

        log.info("📨 OpenClaw message | source={} userId={} msg={}", source, userId, message);

        // Process through the same Claude-powered order service
        String reply = orderService.handleMessage(source, userId, message);

        // Push the reply back to the customer via OpenClaw's /hooks/agent endpoint
        replyClient.deliver(reply, channel, to);

        return ResponseEntity.ok(Map.of(
                "reply", reply,
                "message", reply,
                "channel", channel,
                "to", to
        ));
    }

    private boolean isAuthorized(String authHeader) {
        if (authHeader == null) return false;
        String expected = "Bearer " + webhookToken;
        return expected.equals(authHeader.trim());
    }
}
