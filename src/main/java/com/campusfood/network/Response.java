package com.campusfood.network;

import java.io.Serializable;

/** The server's answer to exactly one {@link Request}. */
public final class Response implements Message {

    private static final long serialVersionUID = 1L;

    private final long requestId;
    private final boolean success;
    private final String message;
    private final Serializable data;

    private Response(long requestId, boolean success, String message, Serializable data) {
        this.requestId = requestId;
        this.success = success;
        this.message = message;
        this.data = data;
    }

    public static Response ok(long requestId, String message, Serializable data) {
        return new Response(requestId, true, message, data);
    }

    public static Response ok(long requestId, Serializable data) {
        return new Response(requestId, true, "OK", data);
    }

    public static Response error(long requestId, String message) {
        return new Response(requestId, false, message, null);
    }

    public long getRequestId() {
        return requestId;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public Serializable getData() {
        return data;
    }

    @Override
    public String toString() {
        return "Response#" + requestId + (success ? " OK " : " ERROR ") + message;
    }
}
