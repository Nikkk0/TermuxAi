package com.termux.app.models;

public class ChatMessage {
    public static final String SENDER_USER = "user";
    public static final String SENDER_GEMINI = "gemini";

    private final String id;
    private final String sender;
    private final String message;
    private final String actionCommand;
    private final String imageBase64;
    private final String modelName;
    private final boolean visible;
    private final long timestamp;

    public ChatMessage(String id, String sender, String message, String actionCommand, long timestamp) {
        this(id, sender, message, actionCommand, null, null, true, timestamp);
    }

    public ChatMessage(String id, String sender, String message, String actionCommand, String imageBase64, String modelName, long timestamp) {
        this(id, sender, message, actionCommand, imageBase64, modelName, true, timestamp);
    }

    public ChatMessage(String id, String sender, String message, String actionCommand, String imageBase64, String modelName, boolean visible, long timestamp) {
        this.id = id;
        this.sender = sender;
        this.message = message;
        this.actionCommand = actionCommand;
        this.imageBase64 = imageBase64;
        this.modelName = modelName;
        this.visible = visible;
        this.timestamp = timestamp;
    }

    public String getId() {
        return id;
    }

    public String getSender() {
        return sender;
    }

    public String getMessage() {
        return message;
    }

    public String getActionCommand() {
        return actionCommand;
    }

    public String getImageBase64() {
        return imageBase64;
    }

    public String getModelName() {
        return modelName;
    }

    public boolean hasImage() {
        return imageBase64 != null && !imageBase64.isEmpty();
    }

    public boolean isVisible() {
        return visible;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public boolean isUser() {
        return SENDER_USER.equals(sender);
    }
}
