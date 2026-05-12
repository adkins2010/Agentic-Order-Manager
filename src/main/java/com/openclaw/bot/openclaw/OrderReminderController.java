package com.openclaw.bot.openclaw;

import com.openclaw.model.Order;
import com.openclaw.model.Order.OrderStatus;
import com.openclaw.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Triggered by OpenClaw cron job to send reminders for pending orders older than 24 hours.
 */
@RestController
@RequestMapping("/webhook/openclaw")
@ConditionalOnExpression("'${bot.mode:openclaw}' == 'openclaw' || '${bot.mode:openclaw}' == 'all'")
public class OrderReminderController {

    private static final Logger log = LoggerFactory.getLogger(OrderReminderController.class);

    private final OrderRepository orderRepository;
    private final OpenClawReplyClient replyClient;

    public OrderReminderController(OrderRepository orderRepository, OpenClawReplyClient replyClient) {
        this.orderRepository = orderRepository;
        this.replyClient = replyClient;
    }

    @Value("${openclaw.webhook.token}")
    private String webhookToken;

    @PostMapping("/reminder")
    public ResponseEntity<Void> sendReminders(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (!isAuthorized(authHeader)) {
            log.warn("⛔ Unauthorized OpenClaw reminder request");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        List<Order> orders = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING, cutoff);
        int remindersSent = 0;

        for (Order o : orders) {
            try {
                if (!StringUtils.hasText(o.getCustomerId())) {
                    log.warn("Skipping reminder for order {} because customerId is blank", o.getId());
                    continue;
                }
                String channel = "telegram".equalsIgnoreCase(o.getSource()) ? "telegram" : "whatsapp";
                String to = o.getCustomerId();
                String text = String.format(
                        "Hello! This is a friendly reminder that your Lite Company order %s is still pending. Total: ₴%s. Reply here if you'd like to confirm any details, or call +380 (50) 760-14-40.",
                        o.getOrderNumber(), o.getTotalUah() == null ? "0" : o.getTotalUah().toPlainString());
                replyClient.deliver(text, channel, to);
                remindersSent++;
            } catch (Exception e) {
                log.error("Failed to send reminder for order {}: {}", o.getId(), e.getMessage(), e);
            }
        }

        log.info("Processed {} pending orders for reminder delivery (cutoff: {})", remindersSent, cutoff);

        return ResponseEntity.ok().build();
    }

    private boolean isAuthorized(String authHeader) {
        if (authHeader == null) return false;
        String expected = "Bearer " + webhookToken;
        return expected.equals(authHeader.trim());
    }
}

