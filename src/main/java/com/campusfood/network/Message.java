package com.campusfood.network;

import java.io.Serializable;

/**
 * Marker for everything that travels over the socket. Messages are Java objects
 * written with {@link java.io.ObjectOutputStream}: {@link Request} goes from client
 * to server, {@link Response} and {@link ServerEvent} go from server to client.
 */
public interface Message extends Serializable {
}
