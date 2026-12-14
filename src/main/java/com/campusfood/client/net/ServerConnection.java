package com.campusfood.client.net;

import com.campusfood.network.NetworkConfig;
import com.campusfood.network.Request;
import com.campusfood.network.Response;
import com.campusfood.network.ServerEvent;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Low-level socket connection of a client. It never blocks the caller:
 * <ul>
 *   <li>a <b>sender thread</b> writes requests to the socket;</li>
 *   <li>a <b>listener thread</b> reads everything the server sends. A
 *       {@link Response} completes the {@link CompletableFuture} of the request with
 *       the same id; a {@link ServerEvent} is passed to the registered listeners.</li>
 * </ul>
 * Because the UI thread only receives futures, the JavaFX window stays responsive
 * even if the network is slow.
 */
public class ServerConnection implements AutoCloseable {

    private final Socket socket;
    private final ObjectOutputStream out;
    private final ObjectInputStream in;
    private final AtomicLong nextRequestId = new AtomicLong();
    private final Map<Long, CompletableFuture<Response>> pending = new ConcurrentHashMap<>();
    private final List<Consumer<ServerEvent>> eventListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> disconnectListeners = new CopyOnWriteArrayList<>();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "client-sender");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean open = true;

    private ServerConnection(Socket socket) throws IOException {
        this.socket = socket;
        this.out = new ObjectOutputStream(socket.getOutputStream());
        this.out.flush();
        this.in = new ObjectInputStream(socket.getInputStream());
        this.in.setObjectInputFilter(NetworkConfig.CLIENT_INPUT_FILTER);
        Thread listener = new Thread(this::listen, "server-listener");
        listener.setDaemon(true);
        listener.start();
    }

    /** Opens a connection; throws if the server cannot be reached within 5 seconds. */
    public static ServerConnection connect(String host, int port) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5_000);
            socket.setTcpNoDelay(true);
            return new ServerConnection(socket);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /** Sends a request; the returned future completes with the server's response. */
    public CompletableFuture<Response> send(Request request) {
        long id = nextRequestId.incrementAndGet();
        request.setId(id);
        CompletableFuture<Response> future = new CompletableFuture<>();
        if (!open) {
            future.completeExceptionally(new IOException("Not connected to the server"));
            return future;
        }
        pending.put(id, future);
        try {
            sender.execute(() -> {
                try {
                    out.writeObject(request);
                    out.reset();
                    out.flush();
                } catch (IOException e) {
                    // e.getMessage() is in the operating system's language ("Broken pipe")
                    future.completeExceptionally(new IOException("Could not send request: the connection was lost", e));
                    handleDisconnect();
                }
            });
        } catch (RejectedExecutionException e) { // connection closed in the meantime
            pending.remove(id);
            future.completeExceptionally(new IOException("Not connected to the server"));
            return future;
        }
        return future
                .orTimeout(NetworkConfig.REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .whenComplete((r, e) -> pending.remove(id));
    }

    /** Listener thread: runs until the connection is closed. */
    private void listen() {
        try {
            while (open) {
                Object obj = in.readObject();
                if (obj instanceof Response) {
                    Response response = (Response) obj;
                    CompletableFuture<Response> future = pending.remove(response.getRequestId());
                    if (future != null) {
                        future.complete(response);
                    }
                } else if (obj instanceof ServerEvent) {
                    ServerEvent event = (ServerEvent) obj;
                    for (Consumer<ServerEvent> l : eventListeners) {
                        try {
                            l.accept(event);
                        } catch (RuntimeException e) {
                            // a faulty listener must not kill the listener thread
                            System.err.println("Event listener failed: " + e);
                        }
                    }
                }
            }
        } catch (IOException | ClassNotFoundException e) {
            // connection lost or closed
        } finally {
            handleDisconnect();
        }
    }

    private void handleDisconnect() {
        boolean wasOpen;
        synchronized (this) {
            wasOpen = open;
            open = false;
        }
        if (!wasOpen) {
            return;
        }
        IOException lost = new IOException("Connection to the server was lost");
        pending.values().forEach(f -> f.completeExceptionally(lost));
        pending.clear();
        closeQuietly();
        disconnectListeners.forEach(Runnable::run);
    }

    public void addEventListener(Consumer<ServerEvent> listener) {
        eventListeners.add(listener);
    }

    public void removeEventListener(Consumer<ServerEvent> listener) {
        eventListeners.remove(listener);
    }

    /** Called (on the listener thread) when the connection drops unexpectedly. */
    public void addDisconnectListener(Runnable listener) {
        disconnectListeners.add(listener);
    }

    public boolean isOpen() {
        return open;
    }

    public String getRemoteAddress() {
        return socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
    }

    @Override
    public void close() {
        synchronized (this) {
            if (!open) {
                return;
            }
            open = false; // intentional close: disconnect listeners are not called
        }
        pending.values().forEach(f -> f.completeExceptionally(new IOException("Connection closed")));
        pending.clear();
        closeQuietly();
    }

    private void closeQuietly() {
        sender.shutdownNow();
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
