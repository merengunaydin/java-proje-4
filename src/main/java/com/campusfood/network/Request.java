package com.campusfood.network;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Objects;

/**
 * A command sent by a client. Each request carries a unique id so that the client
 * can match the asynchronous {@link Response} to the request that caused it.
 * Parameters are stored by name; typed getters convert them back.
 */
public final class Request implements Message {

    private static final long serialVersionUID = 1L;

    private long id;
    private final RequestType type;
    private final HashMap<String, Serializable> params = new HashMap<>();

    public Request(RequestType type) {
        this.type = Objects.requireNonNull(type);
    }

    /** Fluent helper: {@code new Request(LOGIN).with("username", u).with("password", p)}. */
    public Request with(String key, Serializable value) {
        params.put(key, value);
        return this;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public RequestType getType() {
        return type;
    }

    public boolean has(String key) {
        return params.get(key) != null;
    }

    public String getString(String key) {
        Object v = params.get(key);
        return v == null ? null : v.toString();
    }

    public int getInt(String key) {
        Object v = params.get(key);
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        if (v instanceof String) {
            try {
                return Integer.parseInt(((String) v).trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("'" + key + "' must be a whole number");
            }
        }
        throw new IllegalArgumentException("Missing parameter '" + key + "'");
    }

    public LocalDateTime getDateTime(String key) {
        Object v = params.get(key);
        if (v instanceof LocalDateTime) {
            return (LocalDateTime) v;
        }
        throw new IllegalArgumentException("Missing date/time parameter '" + key + "'");
    }

    /** Returns an enum parameter, e.g. {@code getEnum("category", FoodCategory.class)}. */
    public <E extends Enum<E>> E getEnum(String key, Class<E> enumType) {
        Object v = params.get(key);
        if (enumType.isInstance(v)) {
            return enumType.cast(v);
        }
        if (v instanceof String) {
            return Enum.valueOf(enumType, (String) v);
        }
        throw new IllegalArgumentException("Missing parameter '" + key + "'");
    }

    @Override
    public String toString() {
        // never log passwords
        HashMap<String, Serializable> safe = new HashMap<>(params);
        if (safe.containsKey("password")) {
            safe.put("password", "******");
        }
        return "Request#" + id + " " + type + " " + safe;
    }
}
