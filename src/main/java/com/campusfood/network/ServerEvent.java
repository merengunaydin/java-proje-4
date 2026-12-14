package com.campusfood.network;

import java.io.Serializable;
import java.time.LocalDateTime;

/** A message the server pushes to clients on its own (live updates). */
public final class ServerEvent implements Message {

    private static final long serialVersionUID = 1L;

    private final EventType type;
    private final String message;
    private final Serializable data;
    private final LocalDateTime timestamp;

    public ServerEvent(EventType type, String message, Serializable data) {
        this.type = type;
        this.message = message;
        this.data = data;
        this.timestamp = LocalDateTime.now();
    }

    public EventType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public Serializable getData() {
        return data;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    @Override
    public String toString() {
        return "Event " + type + (message == null ? "" : ": " + message);
    }
}
