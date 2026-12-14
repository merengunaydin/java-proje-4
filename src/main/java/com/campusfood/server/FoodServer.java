package com.campusfood.server;

import com.campusfood.network.ServerEvent;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * TCP server that accepts any number of clients.
 * <p>
 * Threads used by the server:
 * <ul>
 *   <li>one <b>accept thread</b> waiting for new connections;</li>
 *   <li>a <b>cached thread pool</b> that runs a reader and a writer task for every
 *       client, so requests of different clients are processed simultaneously;</li>
 *   <li>the <b>expiration monitor</b>, a scheduled background thread
 *       (see {@link ExpirationMonitor}).</li>
 * </ul>
 */
public class FoodServer {

    private static final Logger LOG = Logger.getLogger(FoodServer.class.getName());

    private final int requestedPort;
    private final FoodService service;
    private final ExpirationMonitor expirationMonitor;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger clientCounter = new AtomicInteger();
    private final ExecutorService clientPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r);
        t.setDaemon(true);
        return t;
    });
    private final FoodEventListener broadcaster = this::broadcast;

    private volatile boolean running;
    private ServerSocket serverSocket;

    /**
     * @param port                    TCP port, or 0 to let the OS pick a free one (tests)
     * @param expirationCheckInterval how often the background thread checks expirations
     */
    public FoodServer(int port, FoodService service, Duration expirationCheckInterval) {
        this.requestedPort = port;
        this.service = service;
        this.expirationMonitor = new ExpirationMonitor(service, expirationCheckInterval);
    }

    /**
     * Reserves the port without accepting clients yet. Lets the caller find out that
     * the port is taken before doing any other start-up work. {@link #start()} binds
     * by itself if this was not called.
     *
     * @throws java.net.BindException if another program already uses the port
     */
    public synchronized void bind() throws IOException {
        if (serverSocket == null || serverSocket.isClosed()) {
            serverSocket = new ServerSocket(requestedPort);
        }
    }

    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        bind();
        running = true;
        service.addListener(broadcaster);
        expirationMonitor.start();
        Thread acceptThread = new Thread(this::acceptLoop, "accept-thread");
        acceptThread.setDaemon(true);
        acceptThread.start();
        LOG.info("Server listening on port " + getPort());
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                ClientHandler handler = new ClientHandler(socket, this, service, clientCounter.incrementAndGet());
                clients.add(handler);
                try {
                    clientPool.execute(handler);
                } catch (RejectedExecutionException e) { // server is stopping
                    handler.close();
                    continue;
                }
                LOG.info(handler + " connected (" + clients.size() + " online)");
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "Accept failed", e);
                }
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Accept failed", e);
            }
        }
    }

    /** Sends an event to every connected client. Safe to call from any thread. */
    public void broadcast(ServerEvent event) {
        for (ClientHandler client : clients) {
            client.sendEvent(event);
        }
    }

    /** Runs a task on the client thread pool (used for the writer threads). */
    void execute(Runnable task) {
        clientPool.execute(task);
    }

    void removeClient(ClientHandler handler) {
        if (clients.remove(handler)) {
            LOG.info(handler + " disconnected (" + clients.size() + " online)");
        }
    }

    public int getPort() {
        return serverSocket == null ? requestedPort : serverSocket.getLocalPort();
    }

    public int getConnectedClientCount() {
        return clients.size();
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        service.removeListener(broadcaster);
        expirationMonitor.stop();
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
        for (ClientHandler client : clients) {
            client.close();
        }
        clientPool.shutdownNow();
        try {
            clientPool.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        LOG.info("Server stopped");
    }
}
