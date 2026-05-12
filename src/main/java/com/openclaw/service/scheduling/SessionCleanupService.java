package com.openclaw.service.scheduling;

import com.openclaw.service.ConversationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Evicts conversation sessions that have been inactive for more than 2 hours.
 */
@Service
public class SessionCleanupService {

    private static final Logger log = LoggerFactory.getLogger(SessionCleanupService.class);

    private final ConversationManager conversationManager;

    public SessionCleanupService(ConversationManager conversationManager) {
        this.conversationManager = conversationManager;
    }

    // Run every hour
    @Scheduled(fixedRate = 3600000)
    public void cleanup() {
        Duration maxIdle = Duration.ofHours(2);
        int removed = conversationManager.cleanupInactive(maxIdle);
        log.debug("Session cleanup executed: removed {} sessions idle > {}", removed, maxIdle);
    }
}

