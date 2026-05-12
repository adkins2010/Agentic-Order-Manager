// java
package com.openclaw.service;

import com.openclaw.model.ConversationSession;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ConversationManager {

    private final Map<String, ConversationSession> sessions = new ConcurrentHashMap<>();

    public ConversationSession getOrCreate(String key) {
        return sessions.computeIfAbsent(key, k -> new ConversationSession());
    }

    public ConversationSession get(String key) {
        return sessions.get(key);
    }

    public void remove(String key) {
        sessions.remove(key);
    }

    public int cleanupInactive(Duration maxIdle) {
        Instant cutoff = Instant.now().minus(maxIdle);
        int before = sessions.size();
        sessions.entrySet().removeIf(e -> {
            ConversationSession s = e.getValue();
            Instant last = s.getLastActivity();
            return last == null || last.isBefore(cutoff);
        });
        return before - sessions.size();
    }
}