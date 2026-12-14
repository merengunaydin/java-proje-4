package com.campusfood.network;

/** Shared network constants. */
public final class NetworkConfig {

    public static final String DEFAULT_HOST = "localhost";
    public static final int DEFAULT_PORT = 5555;

    /** How long a client waits for an answer before giving up (milliseconds). */
    public static final long REQUEST_TIMEOUT_MS = 10_000;

    /** Allowed classes: our own classes and the JDK types they contain, nothing else. */
    private static final String ALLOWED_CLASSES = "com.campusfood.**;java.lang.*;java.util.*;java.time.*;!*";

    /**
     * Filter for what the server reads from clients (requests).
     * <ul>
     *   <li>The class list stops "deserialization attacks" with other Serializable classes.</li>
     *   <li>{@code maxarray} matters because ObjectInputStream allocates an array as soon
     *       as it has read its length: without a limit, 30 bytes announcing a 200 MB array
     *       make the server reserve 200 MB before any data arrives.</li>
     * </ul>
     * {@code maxbytes} and {@code maxrefs} are not used: they count everything read since
     * the stream was opened, so they would cut off long sessions. The size of a single
     * request is limited by {@link #MAX_REQUEST_BYTES} instead.
     */
    public static final java.io.ObjectInputFilter SERVER_INPUT_FILTER = java.io.ObjectInputFilter.Config.createFilter(
            "maxdepth=20;maxarray=10000;" + ALLOWED_CLASSES);

    /** Filter for what clients read from the server (responses, events, which may hold long lists). */
    public static final java.io.ObjectInputFilter CLIENT_INPUT_FILTER = java.io.ObjectInputFilter.Config.createFilter(
            "maxdepth=20;maxarray=1000000;" + ALLOWED_CLASSES);

    /** Largest single request the server accepts, in bytes (requests are normally about 1 KB). */
    public static final int MAX_REQUEST_BYTES = 256 * 1024;

    private NetworkConfig() {
    }
}
