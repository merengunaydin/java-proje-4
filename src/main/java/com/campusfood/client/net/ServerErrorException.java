package com.campusfood.client.net;

/**
 * The server answered with an error (e.g. "Only 2 portions left"). Unchecked so it
 * can travel through a CompletableFuture; the message is meant for the user.
 */
public class ServerErrorException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ServerErrorException(String message) {
        super(message);
    }
}
