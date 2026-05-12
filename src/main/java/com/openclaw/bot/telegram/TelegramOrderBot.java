// java
package com.openclaw.bot.telegram;

import com.openclaw.service.OrderProcessingService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.LongPollingSingleThreadUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.generics.TelegramClient;

@Component
@ConditionalOnExpression("('${bot.mode:openclaw}' == 'telegram' || '${bot.mode:openclaw}' == 'all') && T(org.springframework.util.StringUtils).hasText('${telegram.bot.token:}')")
public class TelegramOrderBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(TelegramOrderBot.class);
    private static final String UNSUPPORTED_MESSAGE_REPLY =
            "Please send a text message with the bed model you want, or describe what you need.";

    private final OrderProcessingService orderProcessingService;

    @Value("${telegram.bot.token}")
    private String botToken;

    private TelegramClient telegramClient;

    public TelegramOrderBot(OrderProcessingService orderProcessingService) {
        this.orderProcessingService = orderProcessingService;
    }

    @PostConstruct
    void init() {
        this.telegramClient = new OkHttpTelegramClient(botToken);
        log.info("🤖 TelegramOrderBot initialised");
    }

    @Override
    public String getBotToken() { return botToken; }

    @Override
    public LongPollingSingleThreadUpdateConsumer getUpdatesConsumer() { return this; }

    @Override
    public void consume(Update update) {
        if (update == null || !update.hasMessage()) {
            return;
        }

        var msg = update.getMessage();
        Long chatId = msg.getChatId();
        if (chatId == null) {
            log.warn("Telegram update without chatId ignored");
            return;
        }

        String text = extractIncomingText(msg);
        String userName = resolveUserName(msg);

        if (!StringUtils.hasText(text)) {
            send(chatId, UNSUPPORTED_MESSAGE_REPLY);
            return;
        }

        try {
            String reply = orderProcessingService.handleIncoming(
                    "TELEGRAM",
                    String.valueOf(chatId),
                    userName,
                    text);

            if (StringUtils.hasText(reply)) {
                send(chatId, reply);
            }
        } catch (Exception e) {
            log.error("Telegram processing error", e);
            send(chatId, "⚠️ Sorry — internal error. Please try again.");
        }
    }

    private String extractIncomingText(org.telegram.telegrambots.meta.api.objects.message.Message message) {
        if (message.hasText()) {
            return message.getText();
        }
        return StringUtils.hasText(message.getCaption()) ? message.getCaption() : null;
    }

    private String resolveUserName(org.telegram.telegrambots.meta.api.objects.message.Message message) {
        if (message.getFrom() == null) {
            return null;
        }
        if (StringUtils.hasText(message.getFrom().getUserName())) {
            return message.getFrom().getUserName();
        }
        String fullName = String.format("%s %s",
                StringUtils.hasText(message.getFrom().getFirstName()) ? message.getFrom().getFirstName() : "",
                StringUtils.hasText(message.getFrom().getLastName()) ? message.getFrom().getLastName() : "").trim();
        return StringUtils.hasText(fullName) ? fullName : null;
    }

    private void send(Long chatId, String text) {
        String normalizedText = text == null ? null : text.trim();
        if (chatId == null || !StringUtils.hasText(normalizedText)) {
            return;
        }
        try {
            telegramClient.execute(SendMessage.builder()
                    .chatId(String.valueOf(chatId))
                    .text(normalizedText)
                    .build());
        } catch (Exception e) {
            log.error("Failed to send Telegram reply to {}: {}", chatId, e.getMessage());
        }
    }
}