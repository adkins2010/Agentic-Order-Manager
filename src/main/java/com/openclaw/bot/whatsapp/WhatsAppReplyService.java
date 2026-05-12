package com.openclaw.bot.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

@Service
public class WhatsAppReplyService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppReplyService.class);

    private final RestTemplate restTemplate;

    @Value("${whatsapp.graph.api-url:https://graph.facebook.com/v19.0}")
    private String graphApiUrl;

    @Value("${whatsapp.phone-number-id:}")
    private String phoneNumberId;

    @Value("${whatsapp.access-token:}")
    private String accessToken;

    public WhatsAppReplyService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public void sendTextMessage(String recipient, String text) {
        String normalizedText = text == null ? null : text.trim();
        if (!StringUtils.hasText(recipient) || !StringUtils.hasText(normalizedText)) {
            return;
        }

        String safeText = normalizedText.length() > 4096
                ? normalizedText.substring(0, 4093) + "..."
                : normalizedText;

        if (!StringUtils.hasText(phoneNumberId) || !StringUtils.hasText(accessToken)) {
            log.info("WhatsApp outbound not configured; reply for {} was: {}", recipient, safeText);
            return;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = Map.of(
                "messaging_product", "whatsapp",
                "to", recipient,
                "type", "text",
                "text", Map.of("body", safeText));

        try {
            restTemplate.postForEntity(
                    graphApiUrl + "/" + phoneNumberId + "/messages",
                    new HttpEntity<>(body, headers),
                    String.class);
        } catch (Exception e) {
            log.error("Failed to send WhatsApp reply to {}: {}", recipient, e.getMessage(), e);
        }
    }
}
