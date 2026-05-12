package com.openclaw.bot.openclaw;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sends replies back to customers via the OpenClaw Gateway's /hooks/agent endpoint.
 *
 * OpenClaw receives the message, routes it to the correct channel (Telegram/WhatsApp),
 * and delivers it to the customer — we never talk to Telegram or WhatsApp directly
 * when operating in OpenClaw mode. The existing TelegramOrderBot and
 * WhatsAppWebhookController are still available as standalone fallback.
 *
 * OpenClaw /hooks/agent docs:
 *   https://docs.openclaw.ai/automation/webhook#post-hooksagent
 */
@Service
public class OpenClawReplyClient {

    private static final Logger log = LoggerFactory.getLogger(OpenClawReplyClient.class);

    private final RestTemplate restTemplate;

    public OpenClawReplyClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @Value("${openclaw.gateway.url}")
    private String gatewayUrl;

    @Value("${openclaw.hooks.token}")
    private String hooksToken;

    /**
     * Deliver a reply to a customer via OpenClaw.
     *
     * @param replyText  The bot's response text
     * @param channel    OpenClaw channel name: "telegram", "whatsapp", etc.
     * @param to         Recipient: Telegram chat ID or WhatsApp phone number
     */
    public void deliver(String replyText, String channel, String to) {
        if (!StringUtils.hasText(replyText) || !StringUtils.hasText(channel) || !StringUtils.hasText(to)) {
            log.warn("Skipping OpenClaw delivery because message, channel, or recipient is blank");
            return;
        }
        if (!StringUtils.hasText(gatewayUrl) || !StringUtils.hasText(hooksToken)) {
            log.warn("Skipping OpenClaw delivery because gateway URL or hooks token is not configured");
            return;
        }

        String url = gatewayUrl + "/hooks/agent";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", replyText);
        payload.put("name", "LiteCompanyBot");
        payload.put("deliver", true);
        payload.put("channel", channel);
        payload.put("to", to);
        // Use a fixed session key so all bot replies share context in OpenClaw's main session log
        payload.put("sessionKey", "hook:litebot");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(hooksToken);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url, new HttpEntity<>(payload, headers), String.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("📤 Reply delivered via OpenClaw → {} ({})", to, channel);
            } else {
                log.error("❌ OpenClaw reply failed: {} — {}", response.getStatusCode(), response.getBody());
            }
        } catch (Exception e) {
            log.error("❌ OpenClaw reply exception for {}: {}", to, e.getMessage(), e);
        }
    }
}
