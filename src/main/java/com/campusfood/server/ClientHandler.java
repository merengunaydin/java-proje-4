package com.campusfood.server;

import com.campusfood.exception.AuthenticationException;
import com.campusfood.exception.CampusFoodException;
import com.campusfood.model.FoodCategory;
import com.campusfood.model.Role;
import com.campusfood.model.User;
import com.campusfood.network.Message;
import com.campusfood.network.NetworkConfig;
import com.campusfood.network.Request;
import com.campusfood.network.Response;
import com.campusfood.network.ServerEvent;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serves one connected client. Each handler uses two threads from the server pool:
 * <ul>
 *   <li><b>reader</b> ({@link #run()}): reads requests, calls the {@link FoodService},
 *       and puts the response into the outbox;</li>
 *   <li><b>writer</b> ({@link #writeLoop()}): takes messages from the outbox and writes
 *       them to the socket.</li>
 * </ul>
 * Responses and broadcast events are both put into the same thread-safe
 * {@link BlockingQueue} (producer/consumer pattern), so a slow client never blocks
 * the thread that is broadcasting an event, and writes to the stream never overlap.
 */
public class ClientHandler implements Runnable {

    private static final Logger LOG = Logger.getLogger(ClientHandler.class.getName());
    private static final int OUTBOX_CAPACITY = 1_000;

    private final Socket socket;
    private final FoodServer server;
    private final FoodService service;
    private final int clientNo;
    private final BlockingQueue<Message> outbox = new LinkedBlockingQueue<>(OUTBOX_CAPACITY);
    private final AtomicBoolean open = new AtomicBoolean(true);

    private ObjectOutputStream out;
    /** The logged-in user of this connection (null before login). */
    private volatile User user;

    public ClientHandler(Socket socket, FoodServer server, FoodService service, int clientNo) {
        this.socket = socket;
        this.server = server;
        this.service = service;
        this.clientNo = clientNo;
    }

    /** Reader thread. */
    @Override
    public void run() {
        Thread.currentThread().setName("client-" + clientNo + "-reader");
        try {
            out = new ObjectOutputStream(socket.getOutputStream());
            out.flush(); // send the stream header first, otherwise both sides wait forever
            MessageSizeLimiter limiter = new MessageSizeLimiter(socket.getInputStream(), NetworkConfig.MAX_REQUEST_BYTES);
            ObjectInputStream in = new ObjectInputStream(limiter);
            in.setObjectInputFilter(NetworkConfig.SERVER_INPUT_FILTER);
            server.execute(this::writeLoop);

            while (open.get()) {
                limiter.startMessage();
                Object obj = in.readObject();
                if (!(obj instanceof Request)) {
                    LOG.warning(this + " sent an unknown object: " + obj);
                    continue;
                }
                Request request = (Request) obj;
                LOG.fine(this + " -> " + request);
                enqueue(handle(request));
            }
        } catch (EOFException | SocketException e) {
            // the client closed the connection: normal end
        } catch (IOException | ClassNotFoundException e) {
            LOG.log(Level.WARNING, this + " connection error", e);
        } finally {
            close();
        }
    }

    /** Writer thread. */
    private void writeLoop() {
        Thread.currentThread().setName("client-" + clientNo + "-writer");
        try {
            while (open.get() || !outbox.isEmpty()) {
                Message msg = outbox.poll(500, TimeUnit.MILLISECONDS);
                if (msg == null) {
                    continue;
                }
                out.writeObject(msg);
                // reset() makes the stream forget objects it already sent. Without it,
                // an updated FoodItem would be sent as a reference to the OLD copy.
                out.reset();
                out.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            if (open.get()) {
                LOG.fine(this + " write failed: " + e.getMessage());
            }
        } finally {
            close();
        }
    }

    /**
     * Executes one request and builds the response. Business errors become error
     * responses with a readable message; unexpected errors are logged.
     */
    Response handle(Request req) {
        long id = req.getId();
        try {
            if (req.getType().requiresLogin() && user == null) {
                throw new AuthenticationException("Please log in first");
            }
            switch (req.getType()) {
                case PING:
                    return Response.ok(id, "pong", null);
                case REGISTER: {
                    User created = service.register(req.getString("username"), req.getString("password"),
                            req.getString("fullName"), req.getEnum("role", Role.class),
                            req.getString("studentNumber"), req.getString("cafeteria"), req.getString("staffCode"));
                    return Response.ok(id, "Account created, you can log in now", created);
                }
                case LOGIN: {
                    User loggedIn = service.login(req.getString("username"), req.getString("password"));
                    user = loggedIn;
                    LOG.info(this + " logged in as " + loggedIn);
                    return Response.ok(id, "Welcome, " + loggedIn.getFullName(), loggedIn);
                }
                case LOGOUT:
                    LOG.info(this + " logged out");
                    user = null;
                    return Response.ok(id, "Logged out", null);
                case LIST_AVAILABLE_FOOD:
                    return Response.ok(id, new ArrayList<>(service.listAvailableFood()));
                case GET_STATS:
                    return Response.ok(id, service.getStatistics());
                case RESERVE_FOOD:
                    return Response.ok(id, "Reserved! Show the pickup code at the counter.",
                            service.reserve(user, req.getInt("foodId"), req.getInt("quantity")));
                case CANCEL_RESERVATION:
                    return Response.ok(id, "Reservation cancelled",
                            service.cancelReservation(user, req.getInt("reservationId")));
                case MY_RESERVATIONS:
                    return Response.ok(id, new ArrayList<>(service.listStudentReservations(user)));
                case ADD_FOOD:
                    return Response.ok(id, "Food item published",
                            service.addFood(user, req.getString("name"), req.getString("description"),
                                    req.getEnum("category", FoodCategory.class), req.getInt("quantity"),
                                    req.getDateTime("expiresAt")));
                case UPDATE_QUANTITY:
                    return Response.ok(id, "Quantity updated",
                            service.updateQuantity(user, req.getInt("foodId"), req.getInt("quantity")));
                case REMOVE_FOOD:
                    service.removeFood(user, req.getInt("foodId"));
                    return Response.ok(id, "Food item removed", null);
                case MY_FOOD_ITEMS:
                    return Response.ok(id, new ArrayList<>(service.listCafeteriaFood(user)));
                case CAFETERIA_RESERVATIONS:
                    return Response.ok(id, new ArrayList<>(service.listCafeteriaReservations(user)));
                case MARK_COLLECTED:
                    return Response.ok(id, "Marked as collected",
                            service.markCollected(user, req.getInt("reservationId")));
                default:
                    return Response.error(id, "Unsupported request " + req.getType());
            }
        } catch (CampusFoodException e) {
            return Response.error(id, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Response.error(id, "Invalid request: " + e.getMessage());
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Unexpected error while handling " + req, e);
            return Response.error(id, "Internal server error");
        }
    }

    /** Called by the server (from any thread) to push a live event to this client. */
    public void sendEvent(ServerEvent event) {
        if (user != null) { // only logged-in clients get live updates
            enqueue(event);
        }
    }

    private void enqueue(Message msg) {
        if (!open.get()) {
            return;
        }
        if (!outbox.offer(msg)) {
            LOG.warning(this + " is not reading its messages, disconnecting");
            close();
        }
    }

    public void close() {
        if (open.compareAndSet(true, false)) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // already closed
            }
            server.removeClient(this);
        }
    }

    public User getUser() {
        return user;
    }

    @Override
    public String toString() {
        return "Client#" + clientNo + "(" + socket.getRemoteSocketAddress() + ")";
    }
}
