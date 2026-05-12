package com.openclaw.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ConversationSession {

    private String userId;
    private String source;
    private List<Map<String, String>> messageHistory = new ArrayList<>();
    private Instant lastActivity = Instant.now();

    public ConversationSession() {}

    public ConversationSession(String userId, String source) {
        this.userId = userId;
        this.source = source;
    }

    public void addMessage(String role, String content) {
        messageHistory.add(Map.of("role", role, "content", content));
        if (messageHistory.size() > 40) {
            messageHistory.remove(0);
        }
        this.lastActivity = Instant.now();
    }

    public void clearHistory() {
        messageHistory.clear();
        this.lastActivity = Instant.now();
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public List<Map<String, String>> getMessageHistory() { return messageHistory; }
    public void setMessageHistory(List<Map<String, String>> messageHistory) { this.messageHistory = messageHistory; }

    public Instant getLastActivity() { return lastActivity; }
    public void setLastActivity(Instant lastActivity) { this.lastActivity = lastActivity; }
}
