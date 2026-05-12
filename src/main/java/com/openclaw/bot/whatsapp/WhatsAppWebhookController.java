// java
package com.openclaw.bot.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.openclaw.service.OrderProcessingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/webhook/whatsapp", "/webhooks/whatsapp"})
@ConditionalOnExpression("'${bot.mode:openclaw}' == 'whatsapp' || '${bot.mode:openclaw}' == 'all'")
public class WhatsAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);

    private final OrderProcessingService orderProcessingService;
    private final WhatsAppReplyService whatsAppReplyService;

    @Value("${whatsapp.webhook.verify-token:${whatsapp.verify-token:litebot-verify}}")
    private String verifyToken;

    public WhatsAppWebhookController(OrderProcessingService orderProcessingService,
                                     WhatsAppReplyService whatsAppReplyService) {
        this.orderProcessingService = orderProcessingService;
        this.whatsAppReplyService = whatsAppReplyService;
    }

    @GetMapping
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if ("subscribe".equals(mode) && StringUtils.hasText(verifyToken) && verifyToken.equals(token)) {
            return ResponseEntity.ok(challenge == null ? "" : challenge);
        }
        return ResponseEntity.status(403).body("verification_failed");
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> receive(@RequestBody JsonNode payload) {
        List<IncomingMessage> messages = extractMessages(payload);

        for (IncomingMessage message : messages) {
            String reply = orderProcessingService.handleIncoming(
                    "WHATSAPP", message.customerId(), message.customerName(), message.text());
            whatsAppReplyService.sendTextMessage(message.customerId(), reply);
        }

        return ResponseEntity.ok(Map.of("processed", messages.size()));
    }

    private List<IncomingMessage> extractMessages(JsonNode payload) {
        List<IncomingMessage> messages = new ArrayList<>();

        for (JsonNode entry : payload.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                JsonNode value = change.path("value");

                for (JsonNode messageNode : value.path("messages")) {
                    String from = blankToNull(messageNode.path("from").asText(null));
                    String text = extractMessageText(messageNode);
                    String name = resolveContactName(value.path("contacts"), from);

                    if (StringUtils.hasText(from) && StringUtils.hasText(text)) {
                        messages.add(new IncomingMessage(from, name, text.trim()));
                    }
                }
            }
        }

        log.info("Parsed {} WhatsApp inbound message(s)", messages.size());
        return messages;
    }

    private String extractMessageText(JsonNode messageNode) {
        String text = blankToNull(messageNode.path("text").path("body").asText(null));
        if (text != null) return text;

        text = blankToNull(messageNode.path("button").path("text").asText(null));
        if (text != null) return text;

        text = blankToNull(messageNode.path("interactive").path("button_reply").path("title").asText(null));
        if (text != null) return text;

        text = blankToNull(messageNode.path("interactive").path("list_reply").path("title").asText(null));
        if (text != null) return text;

        text = blankToNull(messageNode.path("image").path("caption").asText(null));
        if (text != null) return text;

        return blankToNull(messageNode.path("document").path("caption").asText(null));
    }

    private String resolveContactName(JsonNode contacts, String from) {
        for (JsonNode contact : contacts) {
            if (from != null && from.equals(contact.path("wa_id").asText(null))) {
                return blankToNull(contact.path("profile").path("name").asText(null));
            }
        }
        return null;
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private record IncomingMessage(String customerId, String customerName, String text) {}
}